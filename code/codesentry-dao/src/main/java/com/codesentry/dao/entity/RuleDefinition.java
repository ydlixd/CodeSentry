package com.codesentry.dao.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.codesentry.common.base.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 规则定义实体，对应表 rule_definition。
 * <p>主键与审计字段（created_by/created_at/updated_by/updated_at/deleted）继承自 com.codesentry.common.base.BaseEntity，由 MyBatis-Plus 自动填充。</p>
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("rule_definition")
public class RuleDefinition extends BaseEntity {

    /** 规则 ID，如 CS-JAVA-SQLI-001 */
    private String ruleId;

    /** 规则名称 */
    private String name;

    /** 执行引擎 */
    private String engineCode;

    /** 语言枚举 */
    private String language;

    /** STYLE/QUALITY/SECURITY/DEPEND/SECRET */
    private String category;

    /** CRITICAL/HIGH/MEDIUM/LOW/INFO */
    private String severity;

    /** CWE 编号 */
    private String cweId;

    /** 规则说明 */
    private String description;

    /** 修复建议 */
    private String remediation;

    /** 检测模式或查询语句 */
    private String patternJson;

    /** 参数定义 JSON Schema */
    private String paramSchema;

    /** 默认参数值 */
    private String defaultParams;

    /** 所属规则包 */
    private Long packId;

    /** 1 内置 0 自定义 */
    private Integer builtin;

    /** 1 启用 0 停用 */
    private Integer status;

    /** 规则版本号 */
    private Integer version;
}
