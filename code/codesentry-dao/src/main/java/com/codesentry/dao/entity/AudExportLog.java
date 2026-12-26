package com.codesentry.dao.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.codesentry.common.base.BaseEntity;
import java.time.LocalDateTime;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 审计材料导出实体，对应表 aud_export_log。
 * <p>主键与审计字段（created_by/created_at/updated_by/updated_at/deleted）继承自 com.codesentry.common.base.BaseEntity，由 MyBatis-Plus 自动填充。</p>
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("aud_export_log")
public class AudExportLog extends BaseEntity {

    /** 导出编号 E+yyyMMdd+6 位序号 */
    private String exportNo;

    /** 范围项目，跨项目导出为 0 */
    private Long projectId;

    /** 范围执行记录，按时间导出时为空 */
    private Long runId;

    /** 事件时间范围起 */
    private LocalDateTime rangeStart;

    /** 事件时间范围止，跨度不超过 90 天 */
    private LocalDateTime rangeEnd;

    /** 证据包内事件条数 */
    private Integer itemCount;

    /** 证据包对象存储键，生成中为空 */
    private String filePath;

    /** 证据包字节数 */
    private Long fileSize;

    /** 证据包 ZIP 的 SHA-256 */
    private String checksum;

    /** 范围内最后一条事件的 hash_cur，即链尾哈希 */
    private String tailHash;

    /** 平台私钥对 manifest 的签名值，Base64 */
    private String signature;

    /** 导出人用户 ID */
    private Long actorId;

    /** 下载有效期，默认导出后 24 小时 */
    private LocalDateTime expireAt;
}
