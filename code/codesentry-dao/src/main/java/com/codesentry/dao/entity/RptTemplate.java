package com.codesentry.dao.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.codesentry.common.base.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 报表模板实体，对应表 rpt_template。
 * <p>主键与审计字段（created_by/created_at/updated_by/updated_at/deleted）继承自 com.codesentry.common.base.BaseEntity，由 MyBatis-Plus 自动填充。</p>
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("rpt_template")
public class RptTemplate extends BaseEntity {

    /** 模板编码，如 TPL-PATROL-WORD */
    private String templateCode;

    /** 模板名称，界面展示 */
    private String templateName;

    /** 报表类型 PATROL/QUALITY/AUDIT */
    private String reportType;

    /** 输出格式 PDF/EXCEL/WORD */
    private String format;

    /** 语义化版本，导出时固化到 rpt_report */
    private String templateVersion;

    /** 对象存储键或本地相对路径 */
    private String storagePath;

    /** 模板文件 SHA-256，加载时校验 */
    private String checksum;

    /** 状态 DRAFT/ACTIVE/RETIRED */
    private String status;

    /** 说明与变更摘要 */
    private String remark;
}
