package com.codesentry.service.rpt;

import org.springframework.core.io.Resource;

/**
 * 下载响应：文件资源、业务文件名与字节数，由控制器拼装 Content-Disposition。
 */
public record ReportDownload(Resource resource, String fileName, long size) {
}
