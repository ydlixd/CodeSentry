package com.codesentry.api.aud;

import com.codesentry.api.aud.dto.AuditExportRequest;
import com.codesentry.common.api.ApiResponse;
import com.codesentry.common.api.PageQuery;
import com.codesentry.common.api.PageResult;
import com.codesentry.common.api.TraceIds;
import com.codesentry.common.error.ErrorCodes;
import com.codesentry.service.aud.AuditChainBrokenException;
import com.codesentry.service.aud.AuditExportService;
import com.codesentry.service.aud.AuditQuery;
import com.codesentry.service.aud.AuditService;
import com.codesentry.service.aud.AuditViews;
import com.codesentry.service.rpt.TimeParams;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * 结果审计接口：事件分页（含链状态）、问题时间线、证据包导出/查询/校验。
 * 时间线链断裂时返回 CS-AUD-1201，并在 data 中携带 broken=true 与断裂位置。
 */
@RestController
@RequestMapping("/api/codesentry/v1/audit")
@RequiredArgsConstructor
public class AuditController {

    private final AuditService auditService;
    private final AuditExportService exportService;

    /** 分页查询审计事件，支持项目、执行、问题、动作、操作人与时间范围过滤。 */
    @GetMapping("/results")
    public ApiResponse<PageResult<AuditViews.EventView>> results(PageQuery pageQuery,
            @RequestParam(required = false) Long projectId,
            @RequestParam(required = false) Long runId,
            @RequestParam(required = false) Long issueId,
            @RequestParam(required = false) String action,
            @RequestParam(required = false) Long actorId,
            @RequestParam(required = false) String startTime,
            @RequestParam(required = false) String endTime) {
        AuditQuery query = new AuditQuery(pageQuery.getPage(), pageQuery.getSize(), projectId, runId, issueId,
                action, actorId, TimeParams.parse(startTime, "startTime"),
                TimeParams.parse(endTime, "endTime"), pageQuery.getKeyword());
        return ApiResponse.ok(auditService.list(query));
    }

    /** 查询单个问题的完整事件时间线，并返回所属项目的整链校验结果。 */
    @GetMapping("/results/{issueId}/timeline")
    public ApiResponse<AuditViews.Timeline> timeline(@PathVariable Long issueId) {
        return ApiResponse.ok(auditService.timeline(issueId));
    }

    /** 生成审计证据包 ZIP（report.pdf + events.xlsx + manifest.json）。 */
    @PostMapping("/exports")
    public ApiResponse<AuditViews.ExportView> createExport(@RequestBody AuditExportRequest request) {
        return ApiResponse.ok(exportService.create(request.projectId(), request.runId(),
                TimeParams.parse(request.rangeStart(), "rangeStart"),
                TimeParams.parse(request.rangeEnd(), "rangeEnd")));
    }

    /** 查询证据包记录。 */
    @GetMapping("/exports/{id}")
    public ApiResponse<AuditViews.ExportView> getExport(@PathVariable Long id) {
        return ApiResponse.ok(exportService.get(id));
    }

    /** 校验证据包：重算签名、ZIP 摘要、包内文件哈希与哈希链。 */
    @PostMapping("/exports/{id}/verify")
    public ApiResponse<AuditViews.VerifyOutcome> verify(@PathVariable Long id) {
        return ApiResponse.ok(exportService.verify(id));
    }

    /** 链断裂的专用响应：HTTP 400 + CS-AUD-1201，data 中标记 broken=true。 */
    @ExceptionHandler(AuditChainBrokenException.class)
    public ResponseEntity<ApiResponse<Map<String, Object>>> handleChainBroken(AuditChainBrokenException e) {
        ApiResponse<Map<String, Object>> body = new ApiResponse<>(ErrorCodes.AUD_CHAIN_BROKEN, e.getMessage(),
                auditService.brokenPayload(e.issueId(), e.chain()), TraceIds.current());
        return ResponseEntity.badRequest().body(body);
    }
}
