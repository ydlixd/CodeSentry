package com.codesentry.api.rul.dto;

import jakarta.validation.constraints.NotNull;
import lombok.Data;

/**
 * 规则集绑定项目请求。
 */
@Data
public class RuleSetBindRequest {

    /** 项目 ID。 */
    @NotNull(message = "项目 ID 不能为空")
    private Long projectId;
}
