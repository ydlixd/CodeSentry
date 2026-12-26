package com.codesentry.api.iss.dto;

import jakarta.validation.constraints.NotNull;
import lombok.Data;

/**
 * 指派责任人请求。
 */
@Data
public class AssignRequest {

    /** 责任人用户 ID。 */
    @NotNull(message = "责任人不能为空")
    private Long assigneeId;
}
