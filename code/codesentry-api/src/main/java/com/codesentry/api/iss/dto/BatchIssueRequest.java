package com.codesentry.api.iss.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import lombok.Data;

import java.util.List;

/**
 * 批量操作请求：ASSIGN / FALSE_POSITIVE / CLOSE。
 */
@Data
public class BatchIssueRequest {

    /** 批量动作。 */
    @NotBlank(message = "批量动作不能为空")
    private String action;

    /** 问题 ID 列表。 */
    @NotEmpty(message = "问题 ID 列表不能为空")
    private List<Long> ids;

    /** 责任人，ASSIGN 时必填。 */
    private Long assigneeId;

    /** 理由，FALSE_POSITIVE 时必填。 */
    private String reason;
}
