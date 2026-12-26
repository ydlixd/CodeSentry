package com.codesentry.api.iss.dto;

import jakarta.validation.constraints.NotNull;
import lombok.Data;

/**
 * 豁免审批请求。
 */
@Data
public class WaiverDecisionRequest {

    /** 是否通过。 */
    @NotNull(message = "审批结论不能为空")
    private Boolean approve;

    /** 审批意见。 */
    private String remark;
}
