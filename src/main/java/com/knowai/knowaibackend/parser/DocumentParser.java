package com.knowai.knowaibackend.parser;

import com.knowai.knowaibackend.domain.document.DocumentPage;

import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.Set;

public interface DocumentParser {


    /**
     *
     * @param inputStream 文件输入流
     * @return 文档页面内容
     * @throws IOException
     */
    List<DocumentPage> parse(InputStream inputStream) throws IOException;

    String supportType();

    /**
     * 声明本解析器支持的全部后缀（小写、不含点）。
     *
     * 默认只返回 {@link #supportType()}，因此原有的单格式解析器
     * （PdfParser / TxtParser）无需任何改动即可继续工作。
     *
     * 多格式解析器（如 Tika）重写此方法返回多个后缀，
     * 新增格式时无需改动分派逻辑与业务代码。
     */
    default Set<String> supportTypes() {
        return Set.of(supportType());
    }


}
