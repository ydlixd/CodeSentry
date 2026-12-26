package com.codesentry.dao.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.codesentry.dao.entity.RuleChangeLog;
import org.apache.ibatis.annotations.Mapper;

/**
 * 规则变更记录（rule_change_log）数据访问接口，继承 MyBatis-Plus BaseMapper 提供单表 CRUD 与分页查询。
 */
@Mapper
public interface RuleChangeLogMapper extends BaseMapper<RuleChangeLog> {
}
