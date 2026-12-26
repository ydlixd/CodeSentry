package com.codesentry.dao.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.codesentry.common.base.BaseEntity;
import java.time.LocalDateTime;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 引擎版本实体，对应表 eng_engine_version。
 * <p>主键与审计字段（created_by/created_at/updated_by/updated_at/deleted）继承自 com.codesentry.common.base.BaseEntity，由 MyBatis-Plus 自动填充。</p>
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("eng_engine_version")
public class EngEngineVersion extends BaseEntity {

    /** 引擎 ID，引用 eng_engine */
    private Long engineId;

    /** 引擎编码冗余列 */
    private String engineCode;

    /** 引擎版本，语义化版本 */
    private String version;

    /** 容器镜像地址或本地 tar 名 */
    private String imageRef;

    /** 可执行文件路径 */
    private String binaryPath;

    /** 产物 SHA-256，用于完整性校验 */
    private String checksum;

    /** 该版本内置规则数 */
    private Integer ruleCount;

    /** 1 当前生效版本 */
    private Integer isCurrent;

    /** 发布或导入时间 */
    private LocalDateTime releasedAt;

    /** AVAILABLE/ACTIVE/DEPRECATED/FAILED */
    private String status;
}
