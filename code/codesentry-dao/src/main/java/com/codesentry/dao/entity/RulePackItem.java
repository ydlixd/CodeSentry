package com.codesentry.dao.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.codesentry.common.base.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 规则包条目实体，对应表 rule_pack_item。
 * <p>主键与审计字段（created_by/created_at/updated_by/updated_at/deleted）继承自 com.codesentry.common.base.BaseEntity，由 MyBatis-Plus 自动填充。</p>
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("rule_pack_item")
public class RulePackItem extends BaseEntity {

    /** 规则包 ID */
    private Long packId;

    /** 规则 ID，如 CS-JAVA-SQLI-001 */
    private String ruleId;

    /** 规则名称快照 */
    private String ruleName;

    /** 语言枚举快照 */
    private String language;

    /** 检测维度快照 */
    private String category;

    /** 风险等级快照 */
    private String severity;

    /** 包内动作 ADD/UPDATE/DELETE/UPSERT */
    private String action;

    /** 规则完整载荷，导入时用于落库 */
    private String payloadJson;

    /** 包内排序号 */
    private Integer sortNo;
}
