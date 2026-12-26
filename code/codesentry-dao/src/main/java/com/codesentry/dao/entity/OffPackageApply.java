package com.codesentry.dao.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.codesentry.common.base.BaseEntity;
import java.time.LocalDateTime;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 离线包导入记录实体，对应表 off_package_apply。
 * <p>主键与审计字段（created_by/created_at/updated_by/updated_at/deleted）继承自 com.codesentry.common.base.BaseEntity，由 MyBatis-Plus 自动填充。</p>
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("off_package_apply")
public class OffPackageApply extends BaseEntity {

    /** 离线包 ID，引用 off_package */
    private Long packageId;

    /** 包编号冗余列 */
    private String packageNo;

    /** 操作类型 IMPORT/ACTIVATE/ROLLBACK */
    private String applyType;

    /** 目标生效版本 */
    private String targetVersion;

    /** 操作前生效版本 */
    private String beforeVersion;

    /** PENDING/SUCCESS/FAILED */
    private String status;

    /** 操作人用户 ID */
    private Long operatorId;

    /** 操作时间 */
    private LocalDateTime appliedAt;

    /** 执行结果或失败原因 */
    private String resultMsg;
}
