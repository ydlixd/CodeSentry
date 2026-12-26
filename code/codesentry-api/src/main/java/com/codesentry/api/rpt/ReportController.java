package com.codesentry.api.rpt;

import com.codesentry.api.rpt.dto.CreateReportRequest;
import com.codesentry.api.rpt.dto.CreateTemplateRequest;
import com.codesentry.api.rpt.dto.IssueExportRequest;
import com.codesentry.common.api.ApiResponse;
import com.codesentry.common.api.PageQuery;
import com.codesentry.common.api.PageResult;
import com.codesentry.common.enums.Enums;
import com.codesentry.common.error.BizException;
import com.codesentry.common.error.ErrorCodes;
import com.codesentry.dao.entity.RptTemplate;
import com.codesentry.service.rpt.ReportDownload;
import com.codesentry.service.rpt.ReportQuery;
import com.codesentry.service.rpt.ReportService;
import com.codesentry.service.rpt.ReportTemplateService;
import com.codesentry.service.rpt.ReportView;
import com.codesentry.service.rpt.TimeParams;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.util.UriUtils;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;

/**
 * 报表接口：创建（同步/异步）、分页列表、详情、下载、模板管理（查询/登记/停用）与问题清单直接导出。
 * 下载返回 ResponseEntity&lt;Resource&gt; 并设置 Content-Disposition；
 * 文件缺失或过期由服务层抛 CS-RPT-7011。
 */
@RestController
@RequestMapping("/api/codesentry/v1")
@RequiredArgsConstructor
public class ReportController {

    private final ReportService reportService;
    private final com.codesentry.service.rpt.ReportPreviewService previewService;
    private final ReportTemplateService templateService;

    /** 创建报表任务，返回任务视图（行数超阈值时为 GENERATING）。 */
    @PostMapping("/reports")
    public ApiResponse<ReportView> create(@Valid @RequestBody CreateReportRequest request) {
        ReportView view = reportService.create(parseType(request.reportType()), parseFormat(request.format()),
                request.projectId(), request.runId(), TimeParams.parse(request.rangeStart(), "rangeStart"),
                TimeParams.parse(request.rangeEnd(), "rangeEnd"));
        return ApiResponse.ok(view);
    }

    /** 分页查询报表，可按类型、格式、状态、项目过滤。 */
    @GetMapping("/reports")
    public ApiResponse<PageResult<ReportView>> list(@ModelAttribute PageQuery pageQuery, // codesentry:ignore CS-SKILL-107 —— PageQuery 只含分页与关键词字段，绑定范围受限
                                                    @RequestParam(required = false) String reportType,
                                                    @RequestParam(required = false) String format,
                                                    @RequestParam(required = false) String status,
                                                    @RequestParam(required = false) Long projectId) {
        return ApiResponse.ok(reportService.list(pageQuery, reportType, format, status, projectId));
    }

    /** 查询报表详情。 */
    @GetMapping("/reports/{id}")
    public ApiResponse<ReportView> get(@PathVariable Long id) {
        return ApiResponse.ok(reportService.get(id));
    }

    /** 下载报表文件。 */
    /** 报表预览模型：与下载件同源，前端据此渲染章节与表格。 */
    @GetMapping("/reports/{id}/model")
    public ApiResponse<com.codesentry.common.report.ReportModel> previewModel(@PathVariable Long id) {
        return ApiResponse.ok(previewService.model(id));
    }

    @GetMapping("/reports/{id}/download")
    public ResponseEntity<Resource> download(@PathVariable Long id) {
        ReportDownload download = reportService.download(id);
        String encoded = UriUtils.encode(download.fileName(), StandardCharsets.UTF_8);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=\"" + encoded + "\"; filename*=UTF-8''" + encoded)
                .contentType(MediaType.APPLICATION_OCTET_STREAM)
                .contentLength(download.size())
                .body(download.resource());
    }

    /** 查询报表模板列表，可按类型、格式与状态过滤。 */
    @GetMapping("/reports/templates")
    public ApiResponse<List<RptTemplate>> templates(@RequestParam(required = false) String reportType,
                                                    @RequestParam(required = false) String format,
                                                    @RequestParam(required = false) String status) {
        return ApiResponse.ok(reportService.templates(reportType, format, status));
    }

    /** 登记报表模板：内容落盘到输出目录 templates/ 子目录并计算 SHA-256。 */
    @PostMapping("/reports/templates")
    public ApiResponse<RptTemplate> createTemplate(@Valid @RequestBody CreateTemplateRequest request) {
        return ApiResponse.ok(templateService.create(request.reportType(), request.format(),
                request.templateName(), request.templateVersion(), request.contentBase64(), request.remark()));
    }

    /** 停用报表模板：置 RETIRED，之后不再被新报表使用，已生成报表不受影响。 */
    @PutMapping("/reports/templates/{id}/retire")
    public ApiResponse<RptTemplate> retireTemplate(@PathVariable Long id) {
        return ApiResponse.ok(templateService.retire(id));
    }

    /** 按筛选条件直接导出问题清单，返回生成的报表任务。 */
    @PostMapping("/issues/export")
    public ApiResponse<ReportView> exportIssues(@Valid @RequestBody IssueExportRequest request) {
        ReportQuery query = new ReportQuery(request.projectId(), request.runId(),
                TimeParams.parse(request.rangeStart(), "rangeStart"),
                TimeParams.parse(request.rangeEnd(), "rangeEnd"),
                request.severity(), request.status(), request.keyword());
        return ApiResponse.ok(reportService.exportIssues(query, parseFormat(request.format())));
    }

    private Enums.ReportType parseType(String value) {
        try {
            return Enums.ReportType.valueOf(value.trim().toUpperCase(Locale.ROOT));
        } catch (Exception e) {
            throw BizException.invalid("报表类型仅支持 PATROL/QUALITY/AUDIT");
        }
    }

    private Enums.ReportFormat parseFormat(String value) {
        try {
            return Enums.ReportFormat.valueOf(value.trim().toUpperCase(Locale.ROOT));
        } catch (Exception e) {
            throw new BizException(ErrorCodes.RPT_FORMAT_UNSUPPORTED, "报表格式仅支持 PDF/EXCEL/WORD");
        }
    }
}
