package com.codesentry.api.rul;

import com.codesentry.api.rul.dto.RuleExclusionCreateRequest;
import com.codesentry.api.rul.dto.RuleSetBindRequest;
import com.codesentry.common.api.ApiResponse;
import com.codesentry.common.api.PageResult;
import com.codesentry.dao.entity.RuleExclusion;
import com.codesentry.service.rul.RuleExclusionCommand;
import com.codesentry.service.rul.RuleExclusionQuery;
import com.codesentry.service.rul.RuleExclusionService;
import com.codesentry.service.rul.RuleSetService;
import com.codesentry.service.rul.RuleSetView;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 规则集与规则级名单接口：规则集查询、项目绑定、项目生效规则集与黑白名单维护。
 */
@RestController
@RequestMapping("/api/codesentry/v1")
@RequiredArgsConstructor
public class RuleSetController {

    private final RuleSetService ruleSetService;
    private final RuleExclusionService ruleExclusionService;

    /** 分页查询规则集。 */
    @GetMapping("/rule-sets")
    public ApiResponse<PageResult<RuleSetView>> listRuleSets(@RequestParam(required = false) String keyword,
                                                             @RequestParam(defaultValue = "1") int page,
                                                             @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.ok(ruleSetService.page(keyword, page, size));
    }

    /** 绑定规则集到项目。 */
    @PostMapping("/rule-sets/{id}/bind")
    public ApiResponse<RuleSetView> bind(@PathVariable Long id,
                                         @Valid @RequestBody RuleSetBindRequest request) {
        return ApiResponse.ok(ruleSetService.bind(id, request.getProjectId()));
    }

    /** 查询项目生效规则集。 */
    @GetMapping("/projects/{projectId}/rule-set")
    public ApiResponse<RuleSetView> projectRuleSet(@PathVariable Long projectId) {
        return ApiResponse.ok(ruleSetService.projectRuleSet(projectId));
    }

    /** 分页查询规则级黑白名单。 */
    @GetMapping("/exclusions")
    public ApiResponse<PageResult<RuleExclusion>> listExclusions(RuleExclusionQuery query) {
        return ApiResponse.ok(ruleExclusionService.page(query));
    }

    /** 新增规则级黑白名单。 */
    @PostMapping("/exclusions")
    public ApiResponse<RuleExclusion> createExclusion(@Valid @RequestBody RuleExclusionCreateRequest request) {
        RuleExclusionCommand command = new RuleExclusionCommand();
        command.setProjectId(request.getProjectId());
        command.setRepoId(request.getRepoId());
        command.setExclusionType(request.getExclusionType());
        command.setMatchType(request.getMatchType());
        command.setMatchValue(request.getMatchValue());
        command.setRuleId(request.getRuleId());
        command.setReason(request.getReason());
        command.setEffectiveDays(request.getEffectiveDays());
        return ApiResponse.ok(ruleExclusionService.create(command));
    }

    /** 撤销规则级名单条目。 */
    @DeleteMapping("/exclusions/{id}")
    public ApiResponse<Void> deleteExclusion(@PathVariable Long id) {
        ruleExclusionService.delete(id);
        return ApiResponse.ok();
    }
}
