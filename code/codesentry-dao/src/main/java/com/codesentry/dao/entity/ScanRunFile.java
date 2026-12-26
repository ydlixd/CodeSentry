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
 * 执行文件明细实体，对应表 scan_run_file。
 * <p>该表按 created_at 月分区，主键为 (id, created_at)，主键由应用侧雪花算法生成，故不继承 BaseEntity 而自行声明主键与审计字段。</p>
 */
@Data
@TableName("scan_run_file")
public class ScanRunFile {

    /** 雪花主键 */
    @TableId(type = IdType.INPUT)
    private Long id;

    /** 执行记录 ID */
    private Long runId;

    /** 仓库内相对路径 */
    private String filePath;

    /** 文件内容 SHA-256 */
    private String fileHash;

    /** 识别语言 */
    private String language;

    /** 总行数 */
    private Integer lineTotal;

    /** 实际分析行数 */
    private Integer lineAnalyzed;

    /** 命中数 */
    private Integer issueCount;

    /** 执行引擎 */
    private String engineCode;

    /** OK/SKIPPED/FAILED */
    private String status;

    /** 单文件耗时毫秒 */
    private Integer costMs;

    /** 跳过原因：二进制/超限/排除 */
    private String skipReason;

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
