package com.codesentry.dao.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.codesentry.dao.entity.RulePackItem;
import org.apache.ibatis.annotations.Mapper;

/**
 * 规则包条目（rule_pack_item）数据访问接口，继承 MyBatis-Plus BaseMapper 提供单表 CRUD 与分页查询。
 */
@Mapper
public interface RulePackItemMapper extends BaseMapper<RulePackItem> {
}
