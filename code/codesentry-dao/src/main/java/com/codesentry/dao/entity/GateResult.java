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
 * 门禁判定结果实体，对应表 gate_result。
 * <p>该表按 created_at 月分区，主键为 (id, created_at)，主键由应用侧雪花算法生成，故不继承 BaseEntity 而自行声明主键与审计字段。</p>
 */
@Data
@TableName("gate_result")
public class GateResult {

    /** 雪花主键 */
    @TableId(type = IdType.INPUT)
    private Long id;

    /** 执行记录 ID */
    private Long runId;

    /** 项目 ID */
    private Long projectId;

    /** 使用的门禁配置 */
    private Long gateConfigId;

    /** PASS/BLOCK/WARN/NOT_READY */
    private String result;

    /** 候选集严重级数量 */
    private Integer criticalCnt;

    /** 候选集高危数量 */
    private Integer highCnt;

    /** 候选中危数量 */
    private Integer mediumCnt;

    /** 候选低危数量 */
    private Integer lowCnt;

    /** 新增问题总数 */
    private Integer newCnt;

    /** 被豁免排除的数量 */
    private Integer waivedCnt;

    /** 判定耗时 */
    private Integer durationMs;

    /** 判定明细，含触发阻断的问题 ID 列表 */
    private String detailJson;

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
