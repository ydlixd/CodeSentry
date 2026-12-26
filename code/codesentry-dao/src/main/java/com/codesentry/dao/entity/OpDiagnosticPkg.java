package com.codesentry.dao.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.codesentry.common.base.BaseEntity;
import java.time.LocalDateTime;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 诊断包实体，对应表 op_diagnostic_pkg。
 * <p>主键与审计字段（created_by/created_at/updated_by/updated_at/deleted）继承自 com.codesentry.common.base.BaseEntity，由 MyBatis-Plus 自动填充。</p>
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("op_diagnostic_pkg")
public class OpDiagnosticPkg extends BaseEntity {

    /** 诊断包编号 D+yyyMMdd+5 位序号 */
    private String packageNo;

    /** 文件名 */
    private String fileName;

    /** 对象存储键，生成中为空 */
    private String storagePath;

    /** 字节数 */
    private Long fileSize;

    /** 诊断包 SHA-256 */
    private String checksum;

    /** 是否包含日志 */
    private Integer includeLogs;

    /** 是否包含脱敏配置 */
    private Integer includeConfig;

    /** GENERATING/READY/FAILED/EXPIRED */
    private String status;

    /** 发起人用户 ID */
    private Long requestedBy;

    /** 下载有效期 */
    private LocalDateTime expireAt;

    /** 失败原因 */
    private String errorMsg;
}
