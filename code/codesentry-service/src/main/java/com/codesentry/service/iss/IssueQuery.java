package com.codesentry.service.iss;

import lombok.Data;

import java.util.List;

/**
 * 问题列表查询条件：由 Controller 直接绑定查询参数，服务层使用 LambdaQueryWrapper 组装。
 */
@Data
public class IssueQuery {

    /** 项目 ID。 */
    private Long projectId;

    /** 执行记录 ID，匹配首次或最近命中。 */
    private Long runId;

    /** 扫描任务 ID：按任务过滤该任务历次执行产生的问题。 */
    private Long taskId;

    /** 风险等级多选。 */
    private List<String> severity;

    /** 问题状态。 */
    private String status;

    /** 规则 ID。 */
    private String ruleId;

    /** 语言。 */
    private String language;

    /** 责任人。 */
    private Long assigneeId;

    /** 关键字，匹配编号、规则名、路径与代码片段。 */
    private String keyword;

    /** 文件路径片段。 */
    private String filePath;

    /** 页码，从 1 开始。 */
    private int page = 1;

    /** 每页条数，上限 200。 */
    private int size = 20;

    /** 页码兜底。 */
    public int getPage() {
        return Math.max(page, 1);
    }

    /** 每页条数兜底。 */
    public int getSize() {
        if (size < 1) {
            return 20;
        }
        return Math.min(size, 200);
    }
}
