package com.codesentry.dao.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.codesentry.dao.entity.RuleSetItem;
import org.apache.ibatis.annotations.Mapper;

/**
 * 规则集启用项（rule_set_item）数据访问接口，继承 MyBatis-Plus BaseMapper 提供单表 CRUD 与分页查询。
 */
@Mapper
public interface RuleSetItemMapper extends BaseMapper<RuleSetItem> {
}
