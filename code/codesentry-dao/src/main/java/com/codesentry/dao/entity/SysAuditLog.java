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
 * 审计日志实体，对应表 sys_audit_log。
 * <p>该表按 created_at 月分区，主键为 (id, created_at)，主键由应用侧雪花算法生成，故不继承 BaseEntity 而自行声明主键与审计字段。</p>
 */
@Data
@TableName("sys_audit_log")
public class SysAuditLog {

    /** 雪花主键 */
    @TableId(type = IdType.INPUT)
    private Long id;

    /** 请求链路 ID */
    private String traceId;

    /** 操作人 ID，系统任务为空 */
    private Long userId;

    /** 操作人登录名快照 */
    private String username;

    /** 域编码 IAM/ACC/SCH/ISS/RUL/RPT/OPS/OFF/ONL */
    private String module;

    /** 动作编码，如 PROJECT_DELETE */
    private String action;

    /** 对象类型 */
    private String objectType;

    /** 对象 ID */
    private String objectId;

    /** 变更前快照（脱敏后） */
    private String beforeJson;

    /** 变更后快照（脱敏后） */
    private String afterJson;

    /** 客户端 IP */
    private String clientIp;

    /** 客户端 UA */
    private String userAgent;

    /** SUCCESS/DENIED/FAILED */
    private String result;

    /** 前一条记录哈希 */
    private String prevHash;

    /** 本条哈希 SHA-256(prev_hash+内容) */
    private String currHash;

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
