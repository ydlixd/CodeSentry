package com.codesentry.dao.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.codesentry.dao.entity.IntToken;
import org.apache.ibatis.annotations.Mapper;

/**
 * 集成访问令牌（int_token）数据访问接口，继承 MyBatis-Plus BaseMapper 提供单表 CRUD 与分页查询。
 */
@Mapper
public interface IntTokenMapper extends BaseMapper<IntToken> {
}
