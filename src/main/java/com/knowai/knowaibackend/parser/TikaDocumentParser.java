package com.knowai.knowaibackend.parser;

import com.knowai.knowaibackend.domain.document.DocumentPage;
import com.knowai.knowaibackend.exception.BusinessException;
import dev.langchain4j.data.document.Document;
import dev.langchain4j.data.document.parser.apache.tika.ApacheTikaDocumentParser;
import org.apache.tika.sax.BodyContentHandler;
import org.springframework.stereotype.Component;

import java.io.InputStream;
import java.util.List;
import java.util.Set;

/**
 * 基于 Apache Tika 的多格式文档解析器。
 *
 * 职责范围：只承接 PDF / TXT 以外的格式（Office、Markdown、HTML、CSV 等）。
 * PDF 仍由 {@link PdfParser} 逐页解析，以保留真实页码供引用溯源使用。
 *
 * 与 PdfParser 的差异：
 * Tika 输出的是整篇纯文本，没有页边界，因此统一记为第 1 页。这不是妥协——
 * Word 等格式的"页"是渲染结果而非文件结构，换台电脑页数就会变，本身不可靠。
 *
 * 线程安全：
 * ApacheTikaDocumentParser 内部持有 parser / contentHandler 实例，不具备线程安全性，
 * 因此每次解析都新建实例，绝不能做成单例字段跨线程复用。
 */
@Component
public class TikaDocumentParser implements DocumentParser {

    /**
     * 解析文本的字符上限。
     *
     * Tika 默认的 BodyContentHandler 不限制写入量（NO_WRITE_LIMIT = -1），
     * 一个异常大的文本型文件可以把堆内存直接撑爆，这里显式设限。
     */
    private static final int MAX_CHARS = 2_000_000;

    @Override
    public List<DocumentPage> parse(InputStream inputStream) {

        // 每次新建：Tika 的 parser / contentHandler 有状态，不可跨线程共享
        ApacheTikaDocumentParser parser = new ApacheTikaDocumentParser(
                null,
                () -> new BodyContentHandler(MAX_CHARS),   // 超限时抛 SAXException，避免 OOM
                null,
                null,
                false);

        try {
            Document document = parser.parse(inputStream);

            DocumentPage page = new DocumentPage();
            // 非 PDF 格式没有可靠页码，统一记为第 1 页（与 TxtParser 语义一致）
            page.setPageNumber(1);
            page.setContent(document.text());

            return List.of(page);
        } catch (RuntimeException e) {
            if (isSizeLimitExceeded(e)) {
                throw new BusinessException("文档内容过长（超过 " + MAX_CHARS + " 字符解析上限），请拆分后再上传");
            }
            throw e;
        }
    }

    /**
     * Tika 把 SAX 层的限流异常包成了 RuntimeException，这里沿 cause 链识别。
     */
    private boolean isSizeLimitExceeded(Throwable e) {
        Throwable t = e;
        while (t != null) {
            String msg = t.getMessage();
            if (msg != null && msg.toLowerCase().contains("text size limit")) {
                return true;
            }
            t = t.getCause();
        }
        return false;
    }

    @Override
    public String supportType() {
        return "tika";
    }

    @Override
    public Set<String> supportTypes() {
        return FileTypeSupport.TIKA_TYPES;
    }
}
