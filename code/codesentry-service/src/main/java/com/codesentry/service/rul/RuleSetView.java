package com.codesentry.service.rul;

import com.codesentry.dao.entity.RuleDefinition;
import com.codesentry.dao.entity.RuleSet;
import com.codesentry.dao.entity.RuleSetItem;
import lombok.Data;

import java.util.List;

/**
 * 规则集视图：规则集主体 + 启停项 + 规则定义明细，供规则集页面与项目绑定页使用。
 */
@Data
public class RuleSetView {

    /** 规则集主体。 */
    private RuleSet ruleSet;

    /** 规则集启停项。 */
    private List<RuleSetItem> items;

    /** 规则定义明细。 */
    private List<RuleDefinition> rules;
}
