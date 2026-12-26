package com.codesentry.api.rul.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 规则级黑白名单创建请求。
 */
@Data
public class RuleExclusionCreateRequest {

    /** 项目 ID。 */
    @NotNull(message = "项目 ID 不能为空")
    private Long projectId;

    /** 仓库 ID。 */
    private Long repoId;

    /** WHITE / BLACK。 */
    @NotBlank(message = "名单类型不能为空")
    private String exclusionType;

    /** PATH / DIR / RULE / FILE。 */
    @NotBlank(message = "匹配维度不能为空")
    private String matchType;

    /** 匹配值。 */
    @NotBlank(message = "匹配值不能为空")
    @Size(max = 512, message = "匹配值不能超过 512 个字符")
    private String matchValue;

    /** 关联规则 ID。 */
    private String ruleId;

    /** 申请理由。 */
    @NotBlank(message = "名单理由不能为空")
    @Size(max = 512, message = "名单理由不能超过 512 个字符")
    private String reason;

    /** 生效天数。 */
    @Min(value = 1, message = "生效天数不能小于 1")
    @Max(value = 180, message = "生效天数不能大于 180")
    private Integer effectiveDays;
}
