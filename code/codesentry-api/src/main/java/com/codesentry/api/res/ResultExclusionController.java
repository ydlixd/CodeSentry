package com.codesentry.api.res;

import com.codesentry.api.res.dto.CreateExclusionRequest;
import com.codesentry.common.api.ApiResponse;
import com.codesentry.common.api.PageQuery;
import com.codesentry.common.api.PageResult;
import com.codesentry.dao.entity.ResExclusion;
import com.codesentry.service.res.ExclusionCommand;
import com.codesentry.service.res.ExclusionService;
import com.codesentry.service.rpt.TimeParams;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 结果级黑白名单接口：分页查询、创建（BLACK 直接生效 / WHITE 待审批）、审批与撤销。
 */
@RestController
@RequestMapping("/api/codesentry/v1/result-exclusions")
@RequiredArgsConstructor
public class ResultExclusionController {

    private final ExclusionService exclusionService;

    /** 分页查询名单，支持类型、状态与项目过滤。 */
    @GetMapping
    public ApiResponse<PageResult<ResExclusion>> list(PageQuery pageQuery,
                                                      @RequestParam(required = false) String type,
                                                      @RequestParam(required = false) String status,
                                                      @RequestParam(required = false) Long projectId) {
        return ApiResponse.ok(exclusionService.list(pageQuery, type, status, projectId));
    }

    /** 创建名单：BLACK 直接 ACTIVE，WHITE 建为 PENDING 待审批。 */
    @PostMapping
    public ApiResponse<ResExclusion> create(@Valid @RequestBody CreateExclusionRequest request) {
        ExclusionCommand command = new ExclusionCommand(request.projectId(), request.type(), request.scope(),
                request.targetRef(), request.reason(), TimeParams.parse(request.validFrom(), "validFrom"),
                TimeParams.parse(request.validTo(), "validTo"));
        return ApiResponse.ok(exclusionService.create(command));
    }

    /** 审批通过白名单，使其进入生效集合。 */
    @PutMapping("/{id}/approve")
    public ApiResponse<ResExclusion> approve(@PathVariable Long id) {
        return ApiResponse.ok(exclusionService.approve(id));
    }

    /** 撤销名单，撤销后不再参与匹配。 */
    @PutMapping("/{id}/revoke")
    public ApiResponse<ResExclusion> revoke(@PathVariable Long id) {
        return ApiResponse.ok(exclusionService.revoke(id));
    }
}
