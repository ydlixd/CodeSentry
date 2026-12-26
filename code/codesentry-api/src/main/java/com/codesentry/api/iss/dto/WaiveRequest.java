package com.codesentry.api.iss.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 申请豁免请求：理由不少于 10 字，天数 1-365。
 */
@Data
public class WaiveRequest {

    /** 豁免理由。 */
    @NotBlank(message = "豁免理由不能为空")
    @Size(min = 10, max = 500, message = "豁免理由需 10-500 字")
    private String reason;

    /** 豁免天数。 */
    @NotNull(message = "豁免天数不能为空")
    @Min(value = 1, message = "豁免天数不能小于 1")
    @Max(value = 365, message = "豁免天数不能大于 365")
    private Integer days;

    /** 计划修复说明。 */
    @Size(max = 500, message = "修复计划不能超过 500 字")
    private String fixPlan;
}
