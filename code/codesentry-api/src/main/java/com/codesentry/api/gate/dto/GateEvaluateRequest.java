package com.codesentry.api.gate.dto;

import jakarta.validation.constraints.NotNull;
import lombok.Data;

/**
 * 门禁判定请求：按执行记录 ID 或项目 + 分支 + 提交号判定。
 */
@Data
public class GateEvaluateRequest {

    /** 项目 ID。 */
    @NotNull(message = "项目 ID 不能为空")
    private Long projectId;

    /** 执行记录 ID，优先使用。 */
    private Long runId;

    /** 分支。 */
    private String branch;

    /** 提交号。 */
    private String commitId;
}
