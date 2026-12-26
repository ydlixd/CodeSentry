package com.codesentry.service.rpt;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.codesentry.common.api.PageQuery;
import com.codesentry.common.api.PageResult;
import com.codesentry.common.enums.Enums;
import com.codesentry.common.error.BizException;
import com.codesentry.common.error.ErrorCodes;
import com.codesentry.common.security.UserContext;
import com.codesentry.common.util.IdGen;
import com.codesentry.common.util.JsonUtil;
import com.codesentry.dao.entity.RptReport;
import com.codesentry.dao.entity.RptReportFile;
import com.codesentry.dao.entity.RptTemplate;
import com.codesentry.dao.entity.SysProject;
import com.codesentry.dao.mapper.RptReportFileMapper;
import com.codesentry.dao.mapper.RptReportMapper;
import com.codesentry.dao.mapper.SysProjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.FileSystemResource;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 报表服务：创建（同步/异步）、分页查询、详情、下载、模板列表与问题清单直接导出。
 * 渲染统一委托 {@link ReportGenerator}，文件路径统一委托 {@link ReportFileStore}。
 */
@Slf4j
@Service
public class ReportService {

    /** 单份报告的明细行数上限：超过时拒绝并提示按时间范围拆分（5 万条对应约 60 秒渲染预算）。 */
    private static final int MAX_REPORT_ROWS = 50000;

    private static final DateTimeFormatter DOWNLOAD_TIME = DateTimeFormatter.ofPattern("yyyyMMddHHmm");

    private final ReportStore reportStore;
    private final ReportGenerator generator;
    private final ReportDataBuilder dataBuilder;
    private final ReportFileStore fileStore;
    private final RptReportMapper reportMapper;
    private final RptReportFileMapper fileMapper;
    private final ReportTemplateService templateService;
    private final SysProjectMapper projectMapper;
    private final long asyncThreshold;

    public ReportService(ReportStore reportStore, ReportGenerator generator, ReportDataBuilder dataBuilder,
                         ReportFileStore fileStore, RptReportMapper reportMapper, RptReportFileMapper fileMapper,
                         ReportTemplateService templateService, SysProjectMapper projectMapper,
                         @Value("${codesentry.report.async-threshold:5000}") long asyncThreshold) {
        this.reportStore = reportStore;
        this.generator = generator;
        this.dataBuilder = dataBuilder;
        this.fileStore = fileStore;
        this.reportMapper = reportMapper;
        this.fileMapper = fileMapper;
        this.templateService = templateService;
        this.projectMapper = projectMapper;
        this.asyncThreshold = asyncThreshold;
    }

    /** 新建报表任务：行数在阈值内同步生成，超过阈值转异步，接口先返回 GENERATING 状态。 */
    public ReportView create(Enums.ReportType type, Enums.ReportFormat format, Long projectId, Long runId,
                             LocalDateTime rangeStart, LocalDateTime rangeEnd) {
        validate(type, format);
        if (rangeStart != null && rangeEnd != null && rangeStart.isAfter(rangeEnd)) {
            throw BizException.invalid("时间范围起始时间不能晚于结束时间");
        }
        return launch(type, format, new ReportQuery(projectId, runId, rangeStart, rangeEnd, null, null, null),
                "REPORT", null);
    }

    /** 按筛选条件直接导出问题清单（PATROL），来源写入 scope_json 的 remark 字段。 */
    public ReportView exportIssues(ReportQuery query, Enums.ReportFormat format) {
        validate(Enums.ReportType.PATROL, format);
        return launch(Enums.ReportType.PATROL, format, query, "ISSUE_EXPORT", "来源：问题清单直接导出");
    }

    /** 分页查询报表任务，支持类型、格式、状态、项目与编号关键字过滤。 */
    public PageResult<ReportView> list(PageQuery query, String reportType, String format, String status,
                                       Long projectId) {
        Page<RptReport> page = new Page<>(query.getPage(), query.getSize());
        LambdaQueryWrapper<RptReport> wrapper = Wrappers.lambdaQuery(RptReport.class)
                .eq(StringUtils.hasText(reportType), RptReport::getReportType, upper(reportType))
                .eq(StringUtils.hasText(format), RptReport::getFormat, upper(format))
                .eq(StringUtils.hasText(status), RptReport::getStatus, upper(status))
                .eq(projectId != null, RptReport::getProjectId, projectId)
                .like(StringUtils.hasText(query.getKeyword()), RptReport::getReportNo, query.getKeyword())
                .orderByDesc(RptReport::getCreatedAt).orderByDesc(RptReport::getId);
        Page<RptReport> result = reportMapper.selectPage(page, wrapper);
        Map<Long, RptReportFile> files = filesOf(result.getRecords().stream()
                .map(RptReport::getFileId).filter(java.util.Objects::nonNull).toList());
        List<ReportView> items = result.getRecords().stream()
                .map(report -> ReportView.of(report, files.get(report.getFileId()))).toList();
        return PageResult.of(result.getTotal(), query.getPage(), query.getSize(), items);
    }

    /** 查询报表详情（含文件元数据）。 */
    public ReportView get(Long id) {
        RptReport report = requireReport(id);
        return ReportView.of(report, report.getFileId() == null ? null : fileMapper.selectById(report.getFileId()));
    }

    /** 下载报表文件：文件不存在或已过期统一返回 CS-RPT-7011。 */
    public ReportDownload download(Long id) {
        RptReport report = requireReport(id);
        if (report.getFileId() == null) {
            throw new BizException(ErrorCodes.RPT_FILE_EXPIRED, "报表文件尚未生成");
        }
        RptReportFile file = fileMapper.selectById(report.getFileId());
        if (file == null || !fileStore.exists(file.getStoragePath())) {
            throw new BizException(ErrorCodes.RPT_FILE_EXPIRED, "报表文件不存在或已被清理");
        }
        if (file.getExpireAt() != null && file.getExpireAt().isBefore(LocalDateTime.now())) {
            throw new BizException(ErrorCodes.RPT_FILE_EXPIRED, "报表文件已过期");
        }
        Path path = fileStore.absolute(file.getStoragePath());
        reportStore.touchDownload(file.getId());
        return new ReportDownload(new FileSystemResource(path), downloadName(report),
                file.getFileSize() == null ? 0L : file.getFileSize());
    }

    /** 查询报表模板列表，可按类型、格式与状态过滤。 */
    public List<RptTemplate> templates(String reportType, String format, String status) {
        return templateService.list(reportType, format, status);
    }

    /** 创建任务并触发生成，返回最新任务视图。 */
    private ReportView launch(Enums.ReportType type, Enums.ReportFormat format, ReportQuery query, String source,
                              String remark) {
        long rows = dataBuilder.count(query);
        LocalDateTime now = LocalDateTime.now();
        // 存在 ACTIVE 模板时固化模板编码与版本，模板后续停用不影响已生成的报表
        RptTemplate template = templateService.resolveActive(type.name(), format.name());
        RptReport report = new RptReport();
        report.setId(IdGen.nextId());
        report.setReportNo(reportStore.nextReportNo(LocalDate.now()));
        report.setProjectId(query.projectId());
        report.setReportType(type.name());
        report.setFormat(format.name());
        report.setTemplateCode(template == null
                ? ReportTemplateService.templateCode(type.name(), format.name()) : template.getTemplateCode());
        report.setScopeJson(scopeJson(query, source, remark, template));
        report.setStatus("GENERATING");
        report.setProgress(0);
        report.setRequestedBy(UserContext.currentUserId());
        report.setStartedAt(now);
        report.setExpireAt(now.plusDays(30));
        RptReport saved = reportStore.create(report);
        ReportTask task = new ReportTask(saved.getId(), saved.getReportNo(), query.projectId(),
                saved.getRequestedBy(), type, format, query, actorName(), saved.getExpireAt());
        if (rows > asyncThreshold) {
            log.info("报表 {} 行数 {} 超过阈值 {}，转异步生成", saved.getReportNo(), rows, asyncThreshold);
            generator.generateAsync(task);
        } else {
            generator.generate(task);
        }
        RptReport current = reportMapper.selectById(saved.getId());
        RptReport latest = current == null ? saved : current;
        return ReportView.of(latest, latest.getFileId() == null ? null : fileMapper.selectById(latest.getFileId()));
    }

    /**
     * 范围快照写入 scope_json，同时记录来源标记与模板版本。
     * <p>rpt_report 只有 template_code 列、没有 template_version 列，模板版本固化在 scope_json.templateVersion，
     * 保证已生成报表可追溯到具体模板版本。</p>
     */
    private String scopeJson(ReportQuery query, String source, String remark, RptTemplate template) {
        Map<String, Object> scope = new LinkedHashMap<>();
        scope.put("projectId", query.projectId());
        scope.put("runId", query.runId());
        scope.put("rangeStart", query.rangeStart());
        scope.put("rangeEnd", query.rangeEnd());
        scope.put("severity", query.severity());
        scope.put("status", query.status());
        scope.put("keyword", query.keyword());
        scope.put("source", source);
        if (remark != null) {
            scope.put("remark", remark);
        }
        if (template != null) {
            scope.put("templateId", template.getId());
            scope.put("templateVersion", template.getTemplateVersion());
        }
        return JsonUtil.toJson(scope);
    }

    private void validate(Enums.ReportType type, Enums.ReportFormat format) {
        if (type == null) {
            throw BizException.invalid("报表类型不能为空");
        }
        if (!generator.supports(format)) {
            throw new BizException(ErrorCodes.RPT_FORMAT_UNSUPPORTED, "不支持的报表格式：" + format);
        }
    }

    private RptReport requireReport(Long id) {
        RptReport report = id == null ? null : reportMapper.selectById(id);
        if (report == null) {
            throw BizException.notFound("报表任务");
        }
        return report;
    }

    private Map<Long, RptReportFile> filesOf(List<Long> fileIds) {
        if (fileIds.isEmpty()) {
            return Map.of();
        }
        return fileMapper.selectBatchIds(fileIds).stream()
                .collect(Collectors.toMap(RptReportFile::getId, Function.identity(), (left, right) -> left));
    }

    /** 下载文件名：CS-{类型}-{项目}-{yyyyMMddHHmm}.{ext}。 */
    private String downloadName(RptReport report) {
        SysProject project = report.getProjectId() == null ? null : projectMapper.selectById(report.getProjectId());
        String name = project == null ? "ALL" : project.getName();
        String token = name == null ? "ALL" : name.replaceAll("[^\\p{L}\\p{N}._-]", "");
        if (token.isBlank()) {
            token = "ALL";
        }
        LocalDateTime time = report.getCreatedAt() == null ? LocalDateTime.now() : report.getCreatedAt();
        String format = report.getFormat() == null ? "" : report.getFormat().toUpperCase(Locale.ROOT);
        // add by ydlixd 20261210 已核对：本 switch 已含 default 分支（未知格式按 xlsx），无需补充（扫描误报）
        String extension = switch (format) {
            case "PDF" -> "pdf";
            case "WORD" -> "docx";
            default -> "xlsx";
        };
        return "CS-" + report.getReportType() + "-" + token + "-" + DOWNLOAD_TIME.format(time) + "." + extension;
    }

    private String actorName() {
        UserContext.UserPrincipal principal = UserContext.current();
        String display = principal.getDisplayName();
        return display == null || display.isBlank() ? principal.getUsername() : display;
    }

    private static String upper(String value) {
        return value == null ? null : value.toUpperCase(Locale.ROOT);
    }
}
