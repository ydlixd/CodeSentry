package com.codesentry.dao.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.codesentry.common.base.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 问题数据流符号引用：记录某条 taint 问题在数据流轨迹里出现的符号（变量/方法/类）及其所在文件，
 * 供增量扫描做"符号 → 既有问题文件"的反向扩散。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("iss_dataflow_ref")
public class IssDataflowRef extends BaseEntity {

    /** 项目 ID。 */
    private Long projectId;

    /** 问题 ID。 */
    private Long issueId;

    /** 首次发现该数据流的执行记录 ID。 */
    private Long runId;

    /** 数据流符号：变量名、方法名或类名。 */
    private String symbol;

    /** 符号所在文件（相对路径）。 */
    private String filePath;
}
