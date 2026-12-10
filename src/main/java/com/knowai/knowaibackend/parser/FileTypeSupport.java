package com.knowai.knowaibackend.parser;

import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

/**
 * 支持的文件后缀白名单（统一小写、不含点）。
 *
 * 这里是唯一的"格式开关"：新增一种格式，只需在本类登记，
 * 解析分派、切分、向量化等业务代码均无需改动。
 *
 * 刻意不放开全部类型——图片需要 OCR（Tika 不做）、压缩包会被递归解析
 * 导致耗时不可控、可执行文件会提取出乱码并白白消耗向量化额度。
 */
public final class FileTypeSupport {

    private FileTypeSupport() {
    }

    /** PDF：由 PdfParser 逐页解析，保留真实页码（引用溯源依赖它） */
    public static final String PDF = "pdf";

    /** 纯文本：由 TxtParser 解析，页码固定为 1 */
    public static final String TXT = "txt";

    /**
     * 交给 Tika 解析的格式。
     *
     * 注意：这些格式本身不存在可靠的"页"概念（Word 的页是渲染结果，
     * 取决于字体、页边距、纸张大小），因此解析结果统一记为第 1 页。
     */
    public static final Set<String> TIKA_TYPES = Set.of(
            // Office 文档
            "doc", "docx", "xls", "xlsx", "ppt", "pptx",
            // 开放文档格式
            "rtf", "odt", "ods", "odp",
            // 文本 / 结构化文本
            "md", "csv", "json", "xml", "html", "htm", "log", "yaml", "yml"
    );

    /** 全部允许上传的后缀 */
    public static final Set<String> SUPPORTED;

    static {
        Set<String> all = new HashSet<>();
        all.add(PDF);
        all.add(TXT);
        all.addAll(TIKA_TYPES);
        SUPPORTED = Collections.unmodifiableSet(all);
    }

    /**
     * 判断后缀是否受支持（入参需已归一化为小写、不含点）。
     */
    public static boolean isSupported(String suffix) {
        return suffix != null && SUPPORTED.contains(suffix);
    }

    /**
     * 用于错误提示的格式清单（按类别展示，避免一长串后缀吓到用户）。
     */
    public static String supportedDescription() {
        return "PDF、TXT、Word(doc/docx)、Excel(xls/xlsx)、PPT(ppt/pptx)、"
                + "Markdown、HTML、CSV、JSON、XML、RTF、OpenDocument";
    }
}
