package com.codesentry.dao.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.codesentry.common.base.BaseEntity;
import java.time.LocalDateTime;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 源码包与中间产物实体，对应表 scan_artifact。
 * <p>主键与审计字段（created_by/created_at/updated_by/updated_at/deleted）继承自 com.codesentry.common.base.BaseEntity，由 MyBatis-Plus 自动填充。</p>
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("scan_artifact")
public class ScanArtifact extends BaseEntity {

    /** 执行记录 ID */
    private Long runId;

    /** 项目 ID */
    private Long projectId;

    /** 产物类型 SOURCE/SARIF/REPORT/PATCH */
    private String artifactType;

    /** 文件名 */
    private String fileName;

    /** 对象存储键或本地相对路径 */
    private String storagePath;

    /** 字节数 */
    private Long fileSize;

    /** 文件 SHA-256 */
    private String checksum;

    /** 保留到期时间，空为长期 */
    private LocalDateTime expireAt;
}
