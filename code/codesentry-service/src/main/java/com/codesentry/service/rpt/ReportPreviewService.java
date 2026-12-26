package com.codesentry.service.rpt;

import com.codesentry.common.enums.Enums;
import com.codesentry.common.report.ReportModel;
import com.codesentry.dao.entity.RptReport;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/**
 * 报表预览模型服务：按报表记录重建与下载件同源的 {@link ReportModel}，
 * 供前端预览直接渲染，保证"预览所见 = 下载所得"。
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class ReportPreviewService {

    private final com.codesentry.dao.mapper.RptReportMapper reportMapper;
    private final ReportDataBuilder dataBuilder;

    /** 按报表 ID 重建模型；报表不存在抛 CS-RPT 业务异常。 */
    public ReportModel model(Long reportId) {
        RptReport report = reportMapper.selectById(reportId);
        if (report == null) {
            throw com.codesentry.common.error.BizException.of(
                    com.codesentry.common.error.ErrorCodes.SYS_NOT_FOUND, "报表不存在：" + reportId);
        }
        ReportQuery query = resolveQuery(report);
        String generatedBy = report.getRequestedBy() == null
                ? "系统" : String.valueOf(report.getRequestedBy());
        return dataBuilder.build(report.getReportNo(), parseType(report.getReportType()), query, generatedBy);
    }

    /** 优先按执行记录重建，其次按项目，最后按全平台。 */
    private ReportQuery resolveQuery(RptReport report) {
        Long runId = scopeLong(report.getScopeJson(), "runId");
        Long projectId = report.getProjectId();
        if (projectId == null) {
            projectId = scopeLong(report.getScopeJson(), "projectId");
        }
        return new ReportQuery(projectId, runId, null, null, null, null, null);
    }

    /** 从 scopeJson 中取数值字段；解析失败返回 null。 */
    private Long scopeLong(String scopeJson, String key) {
        if (scopeJson == null || scopeJson.isBlank()) {
            return null;
        }
        try {
            var node = com.codesentry.common.util.JsonUtil.mapper().readTree(scopeJson);
            if (node.hasNonNull(key)) {
                return node.get(key).asLong();
            }
        } catch (Exception e) {
            // add by ydlixd 20261210 原问题：空 catch 吞异常，范围 JSON 不可解析时无任何痕迹；现改为：补 debug 日志（步骤：解析报表 scopeJson 取查询条件；影响：按"无该条件"降级，不改变预览结果）
            log.debug("报表范围 JSON 字段 {} 解析失败，预览按无该条件处理：{}", key, e.getMessage());
        }
        return null;
    }

    private Enums.ReportType parseType(String type) {
        try {
            return Enums.ReportType.valueOf(type == null ? "PATROL" : type.toUpperCase());
        } catch (IllegalArgumentException e) {
            return Enums.ReportType.PATROL;
        }
    }
}
