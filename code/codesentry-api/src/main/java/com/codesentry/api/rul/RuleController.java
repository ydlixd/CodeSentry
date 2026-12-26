package com.codesentry.api.rul;

import com.codesentry.api.rul.dto.RuleCreateRequest;
import com.codesentry.api.rul.dto.RuleUpdateRequest;
import com.codesentry.common.api.ApiResponse;
import com.codesentry.common.error.BizException;
import com.codesentry.common.api.PageResult;
import com.codesentry.dao.entity.RuleDefinition;
import com.codesentry.dao.entity.RuleParam;
import com.codesentry.service.rul.RuleCreateCommand;
import com.codesentry.service.rul.RuleQuery;
import com.codesentry.service.rul.RuleService;
import com.codesentry.service.rul.RuleUpdateCommand;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 规则接口：规则分页查询、详情、更新（启停与参数）与自定义正则规则创建。
 */
@RestController
@RequestMapping("/api/codesentry/v1")
@RequiredArgsConstructor
public class RuleController {

    private final RuleService ruleService;
    private final com.codesentry.service.rul.SkillRuleImporter skillRuleImporter;

    /** 分页查询规则。 */
    @GetMapping("/rules")
    public ApiResponse<PageResult<RuleDefinition>> list(RuleQuery query) {
        return ApiResponse.ok(ruleService.page(query));
    }

    /** 查询规则详情。 */
    @GetMapping("/rules/{id}")
    public ApiResponse<RuleDefinition> detail(@PathVariable String id) {
        return ApiResponse.ok(ruleService.detail(id));
    }

    /** 查询规则参数覆盖。 */
    @GetMapping("/rules/{id}/params")
    public ApiResponse<List<RuleParam>> params(@PathVariable String id) {
        return ApiResponse.ok(ruleService.params(id));
    }

    /** 更新规则（启停、等级、检测模式与参数）。 */
    @PutMapping("/rules/{id}")
    public ApiResponse<RuleDefinition> update(@PathVariable String id,
                                              @Valid @RequestBody RuleUpdateRequest request) {
        RuleUpdateCommand command = new RuleUpdateCommand();
        command.setName(request.getName());
        command.setSeverity(request.getSeverity());
        command.setCategory(request.getCategory());
        command.setDescription(request.getDescription());
        command.setRemediation(request.getRemediation());
        command.setPatternJson(request.getPatternJson());
        command.setStatus(request.getStatus());
        command.setParams(request.getParams());
        command.setReason(request.getReason());
        return ApiResponse.ok(ruleService.update(id, command));
    }

    /** 创建自定义正则规则。 */
    @PostMapping("/rules")
    public ApiResponse<RuleDefinition> create(@Valid @RequestBody RuleCreateRequest request) {
        RuleCreateCommand command = new RuleCreateCommand();
        command.setRuleId(request.getRuleId());
        command.setName(request.getName());
        command.setLanguage(request.getLanguage());
        command.setCategory(request.getCategory());
        command.setCategories(request.getCategories());
        command.setSeverity(request.getSeverity());
        command.setPattern(request.getPattern());
        command.setFlags(request.getFlags());
        command.setPatternJson(request.getPatternJson());
        command.setMessage(request.getMessage());
        command.setDescription(request.getDescription());
        command.setRemediation(request.getRemediation());
        command.setCweId(request.getCweId());
        command.setParams(request.getParams());
        command.setReason(request.getReason());
        return ApiResponse.ok(ruleService.create(command));
    }

    /**
     * 导入标准 skills 文档生成规则明细。
     *
     * <p>请求体传 Markdown 全文（前端读取 skill 文件后提交），服务端解析
     * 分类小节与分类表格，生成 type=manual 的人工复核规则，可选绑定到规则集。</p>
     */
    @PostMapping("/rules/import-skills")
    public ApiResponse<com.codesentry.service.rul.SkillRuleImporter.ImportResult> importSkills(
            @RequestBody java.util.Map<String, String> request) {
        String content = request.get("content");
        if (content == null || content.isBlank()) {
            throw BizException.invalid("技能文档内容不能为空");
        }
        return ApiResponse.ok(skillRuleImporter.importFromMarkdown(content,
                request.get("ruleSetCode"), request.get("category"), request.get("language")));
    }
}
