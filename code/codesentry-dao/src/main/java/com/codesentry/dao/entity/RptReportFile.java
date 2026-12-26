package com.codesentry.dao.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.codesentry.common.base.BaseEntity;
import java.time.LocalDateTime;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 报表文件实体，对应表 rpt_report_file。
 * <p>主键与审计字段（created_by/created_at/updated_by/updated_at/deleted）继承自 com.codesentry.common.base.BaseEntity，由 MyBatis-Plus 自动填充。</p>
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("rpt_report_file")
public class RptReportFile extends BaseEntity {

    /** 报表任务 ID，引用 rpt_report */
    private Long reportId;

    /** 项目 ID，空为跨项目报表 */
    private Long projectId;

    /** 文件名，含扩展名 */
    private String fileName;

    /** 文件格式 PDF/EXCEL/WORD */
    private String format;

    /** 对象存储键或本地相对路径 */
    private String storagePath;

    /** 字节数 */
    private Long fileSize;

    /** 文件 SHA-256，下载前校验 */
    private String checksum;

    /** 文件内问题条目数 */
    private Integer rowCount;

    /** 下载次数 */
    private Integer downloadCount;

    /** 下载链接有效期，默认生成后 24 小时 */
    private LocalDateTime expireAt;

    /** GENERATING/READY/EXPIRED/FAILED */
    private String status;
}
