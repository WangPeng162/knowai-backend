package com.knowai.knowaibackend.service.impl;

import com.knowai.knowaibackend.domain.document.ChunkData;
import com.knowai.knowaibackend.domain.document.DocumentPage;
import com.knowai.knowaibackend.entity.KnowledgeDocument;
import com.knowai.knowaibackend.exception.BusinessException;
import com.knowai.knowaibackend.parser.DocumentParser;
import com.knowai.knowaibackend.parser.FileTypeSupport;
import com.knowai.knowaibackend.service.*;
import com.knowai.knowaibackend.splitter.ChunkSplitter;
import com.knowai.knowaibackend.utils.OssUtil;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import dev.langchain4j.data.document.BlankDocumentException;

import java.io.InputStream;
import java.util.List;


@RequiredArgsConstructor
@Service
public class DocumentParseServiceImpl implements DocumentParseService {

    private final KnowledgeService knowledgeService;

    private final EmbeddingService embeddingService;

    private final KnowledgeDocumentService documentService;

    private final List<DocumentParser> parsers;

    private final ChunkSplitter chunkSplitter;

    private final KnowledgeChunkService chunkService;

    private final OssUtil ossUtil;

    //Parser选择器
    /**
     * 按后缀选择解析器。
     *
     * 匹配的是 supportTypes()（可返回多个后缀），所以一个解析器能覆盖多种格式；
     * 新增格式只需在 {@link FileTypeSupport} 登记，本方法无需改动。
     *
     * 找不到解析器时抛业务异常（而不是 RuntimeException），让调用方能识别为
     * "用户输入问题"而非"系统故障"，并给出可读的格式清单。
     */
    private DocumentParser getParser(String suffix) {
        String normalized = suffix == null ? "" : suffix.toLowerCase().trim();

        for (DocumentParser parser : parsers) {
            if (parser.supportTypes().contains(normalized)) {
                return parser;
            }
        }

        throw new BusinessException("暂不支持 ." + normalized + " 格式，目前支持："
                + FileTypeSupport.supportedDescription());
    }

    @Override
    public void parseDocument(Long documentId) {

        //1.根据documentId查询文档
        KnowledgeDocument document = documentService.getById(documentId);

        if (document == null) {
            throw new BusinessException("文档不存在");
        }

        //2.修改状态（解析中）
        documentService.updateStatus(documentId, KnowledgeDocument.STATUS_PARSING);

        //3.获取文件后缀
        String suffix = document.getFileSuffix();

        try (InputStream inputStream = ossUtil.download(document.getFilePath())) {

            //4.找到对应解析器
            //  必须放在 try 内：找不到解析器时同样要把状态置为失败，
            //  否则文档会永久停留在"解析中"（原实现就存在这个漏洞）
            DocumentParser parser = getParser(suffix);

            //5.调用parser解析文档
            List<DocumentPage> pages = parser.parse(inputStream);

            //6.切分chunk
            List<ChunkData> chunks = chunkSplitter.split(pages);

            //6.1 没切出内容就不要继续：否则会先删掉旧 chunk 再插入空数据
            if (chunks.isEmpty()) {
                throw new BusinessException("未从文档中提取到有效内容（可能是空文档或扫描件）");
            }

            //7.清理旧 embedding（必须在 replaceChunks 删旧 chunk 之前）
            embeddingService.deleteEmbeddingByDocumentId(documentId);

            //8.保存
            //chunkService.saveChunks(documentId,chunks);
            chunkService.replaceChunks(documentId, chunks);

            //9.向量化
            embeddingService.generateEmbedding(documentId);

            //10.修改状态（解析成功）
            documentService.updateStatus(documentId, KnowledgeDocument.STATUS_SUCCESS);

        } catch (BusinessException e) {
            // 业务异常（格式不支持 / 内容为空 / 超出解析上限）：原样透传，前端能看到真实原因
            documentService.updateStatus(documentId, KnowledgeDocument.STATUS_FAIL);
            throw e;

        } catch (BlankDocumentException e) {
            // Tika 对空文档、纯图片型文档抛此异常
            documentService.updateStatus(documentId, KnowledgeDocument.STATUS_FAIL);
            throw new BusinessException("该文档没有可提取的文本内容（可能是扫描件或图片型文档），请上传文字版");

        } catch (Exception e) {
            //修改状态（解析失败）
            documentService.updateStatus(documentId, KnowledgeDocument.STATUS_FAIL);

            throw new RuntimeException("文档解析失败", e);
        }
    }

    @Override
    public boolean deleteDocument(Long documentId) {

        //1.根据documentId查询文档
        KnowledgeDocument document = documentService.getById(documentId);

        //1.1判断
        if (document == null){
            throw new BusinessException("文档不存在");
        }

        //1.2拿到关联knowledge
        Long knowledgeId = document.getKnowledgeId();

        documentService.checkKnowledgeOwnership(knowledgeId);

        //2.删除向量
        embeddingService.deleteEmbeddingByDocumentId(documentId);

        //3.删除chunk
        chunkService.deleteByDocumentId(documentId);

        //4.删除document
        return documentService.removeById(documentId);

    }
}
