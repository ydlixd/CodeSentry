package com.codesentry.api.iss;

import com.codesentry.api.iss.dto.AssignRequest;
import com.codesentry.api.iss.dto.BatchIssueRequest;
import com.codesentry.api.iss.dto.CloseRequest;
import com.codesentry.api.iss.dto.FalsePositiveRequest;
import com.codesentry.api.iss.dto.FixRequest;
import com.codesentry.api.iss.dto.ReopenRequest;
import com.codesentry.api.iss.dto.WaiveRequest;
import com.codesentry.api.iss.dto.WaiverDecisionRequest;
import com.codesentry.common.api.ApiResponse;
import com.codesentry.common.api.PageResult;
import com.codesentry.dao.entity.IssIssue;
import com.codesentry.dao.entity.IssIssueEvent;
import com.codesentry.dao.entity.IssIssueRetest;
import com.codesentry.dao.entity.IssWaiver;
import com.codesentry.service.iss.BatchResult;
import com.codesentry.service.iss.IssueDetailView;
import com.codesentry.service.iss.IssueQuery;
import com.codesentry.service.iss.IssueRow;
import com.codesentry.service.iss.IssueService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 问题闭环接口：列表、详情、事件、指派、修复、误报、豁免、复测、批量操作与豁免审批。
 */
@RestController
@RequestMapping("/api/codesentry/v1")
@RequiredArgsConstructor
public class IssueController {

    private final IssueService issueService;

    /** 分页查询问题列表。 */
    @GetMapping("/issues")
    public ApiResponse<PageResult<IssueRow>> list(IssueQuery query) {
        return ApiResponse.ok(issueService.list(query));
    }

    /** 查询问题详情。 */
    @GetMapping("/issues/{id}")
    public ApiResponse<IssueDetailView> detail(@PathVariable Long id) {
        return ApiResponse.ok(issueService.detail(id));
    }

    /** 分页查询问题流转事件。 */
    @GetMapping("/issues/{id}/events")
    public ApiResponse<PageResult<IssIssueEvent>> events(@PathVariable Long id,
                                                         @RequestParam(defaultValue = "1") int page,
                                                         @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.ok(issueService.events(id, page, size));
    }

    /** 指派责任人。 */
    @PostMapping("/issues/{id}/assign")
    public ApiResponse<IssIssue> assign(@PathVariable Long id, @Valid @RequestBody AssignRequest request) {
        return ApiResponse.ok(issueService.assign(id, request.getAssigneeId()));
    }

    /** 标记修复。 */
    @PostMapping("/issues/{id}/fix")
    public ApiResponse<IssIssue> fix(@PathVariable Long id, @Valid @RequestBody FixRequest request) {
        return ApiResponse.ok(issueService.fix(id, request.getRemark(), request.getCommitId()));
    }

    /** 标记误报。 */
    @PostMapping("/issues/{id}/false-positive")
    public ApiResponse<IssIssue> falsePositive(@PathVariable Long id,
                                               @Valid @RequestBody FalsePositiveRequest request) {
        return ApiResponse.ok(issueService.falsePositive(id, request.getReason()));
    }

    /** 申请豁免。 */
    @PostMapping("/issues/{id}/waive")
    public ApiResponse<IssWaiver> waive(@PathVariable Long id, @Valid @RequestBody WaiveRequest request) {
        return ApiResponse.ok(issueService.applyWaiver(id, request.getReason(), request.getDays(),
                request.getFixPlan()));
    }

    /** 重新打开问题。 */
    @PostMapping("/issues/{id}/reopen")
    public ApiResponse<IssIssue> reopen(@PathVariable Long id, @RequestBody(required = false) ReopenRequest request) {
        return ApiResponse.ok(issueService.reopen(id, request == null ? null : request.getRemark()));
    }

    /** 关闭问题。 */
    @PostMapping("/issues/{id}/close")
    public ApiResponse<IssIssue> close(@PathVariable Long id, @RequestBody(required = false) CloseRequest request) {
        return ApiResponse.ok(issueService.close(id, request == null ? null : request.getRemark()));
    }

    /** 发起或查询复测。 */
    @PostMapping("/issues/{id}/retest")
    public ApiResponse<IssIssueRetest> retest(@PathVariable Long id) {
        return ApiResponse.ok(issueService.retest(id));
    }

    /** 批量操作问题。 */
    @PostMapping("/issues/batch")
    public ApiResponse<BatchResult> batch(@Valid @RequestBody BatchIssueRequest request) {
        return ApiResponse.ok(issueService.batch(request.getAction(), request.getIds(),
                request.getAssigneeId(), request.getReason()));
    }

    /** 分页查询豁免申请。 */
    @GetMapping("/waivers")
    public ApiResponse<PageResult<IssWaiver>> waivers(@RequestParam(required = false) Long projectId,
                                                      @RequestParam(required = false) String status,
                                                      @RequestParam(defaultValue = "1") int page,
                                                      @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.ok(issueService.waivers(projectId, status, page, size));
    }

    /** 豁免审批。 */
    @PostMapping("/waivers/{id}/decision")
    public ApiResponse<IssWaiver> decideWaiver(@PathVariable Long id,
                                               @Valid @RequestBody WaiverDecisionRequest request) {
        return ApiResponse.ok(issueService.decideWaiver(id, request.getApprove(), request.getRemark()));
    }
}
