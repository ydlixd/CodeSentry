package com.codesentry.dao.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.LocalDateTime;
import lombok.Data;

/**
 * 问题实体，对应表 iss_issue。
 * <p>该表按 created_at 月分区，主键为 (id, created_at)，主键由应用侧雪花算法生成，故不继承 BaseEntity 而自行声明主键与审计字段。</p>
 */
@Data
@TableName("iss_issue")
public class IssIssue {

    /** 雪花主键 */
    @TableId(type = IdType.INPUT)
    private Long id;

    /** 问题编号 I+yyyMMdd+6 位序号 */
    private String issueNo;

    /** SHA-256(ruleId+路径+contextSimHash) */
    private String fingerprint;

    /** 命中内容哈希，区分同文件同规则多实例 */
    private String occurrenceHash;

    /** 首次命中的执行记录 */
    private Long runId;

    /** 最近命中的执行记录 */
    private Long lastRunId;

    /** 项目 ID */
    private Long projectId;

    /** 仓库 ID */
    private Long repoId;

    /** 规则 ID */
    private String ruleId;

    /** 规则名称快照 */
    private String ruleName;

    /** 风险等级枚举 */
    private String severity;

    /** 检测维度枚举 */
    private String category;

    /** 语言枚举 */
    private String language;

    /** 仓库内相对路径 */
    private String filePath;

    /** 起始行 */
    private Integer lineStart;

    /** 结束行 */
    private Integer lineEnd;

    /** 命中代码片段，最多 2000 字符 */
    private String codeSnippet;

    /** 污点数据流轨迹（Semgrep dataflow traces，JSON） */
    private String dataflowJson;

    /** 轨迹中的源/汇/传播符号，逗号分隔 */
    private String dataflowSymbols;

    /** 上下文 SimHash64 */
    private Long contextSimhash;

    /** 1 基线问题 0 新增 */
    private Integer isBaseline;

    /** 问题状态枚举 */
    private String status;

    /** 责任人 */
    private Long assigneeId;

    /** 生效豁免 ID */
    private Long waiverId;

    /** 首次发现时间 */
    private LocalDateTime firstFoundAt;

    /** 最近命中时间 */
    private LocalDateTime lastFoundAt;

    /** 复测次数 */
    private Integer retestCount;

    /** 创建人用户 ID */
    @TableField(fill = FieldFill.INSERT)
    private Long createdBy;

    /** 创建时间，UTC */
    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;

    /** 最后修改人用户 ID */
    @TableField(fill = FieldFill.INSERT_UPDATE)
    private Long updatedBy;

    /** 最后修改时间，UTC，更新时自动刷新 */
    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updatedAt;

    /** 逻辑删除标记，0 正常 1 删除 */
    @TableLogic
    @TableField(fill = FieldFill.INSERT)
    private Integer deleted;
}
