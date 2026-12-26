package com.codesentry.service.gate;

import lombok.Data;

/**
 * 门禁判定命令：按执行记录 ID 或分支 + 提交号定位待判定的扫描。
 */
@Data
public class GateEvaluateCommand {

    /** 项目 ID。 */
    private Long projectId;

    /** 执行记录 ID，优先使用。 */
    private Long runId;

    /** 分支，runId 为空时按分支 + 提交号定位最近一次成功扫描。 */
    private String branch;

    /** 提交号。 */
    private String commitId;
}
