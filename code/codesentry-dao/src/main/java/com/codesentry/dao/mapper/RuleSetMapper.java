package com.codesentry.dao.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.codesentry.dao.entity.RuleSet;
import org.apache.ibatis.annotations.Mapper;

/**
 * 规则集（rule_set）数据访问接口，继承 MyBatis-Plus BaseMapper 提供单表 CRUD 与分页查询。
 */
@Mapper
public interface RuleSetMapper extends BaseMapper<RuleSet> {
}
