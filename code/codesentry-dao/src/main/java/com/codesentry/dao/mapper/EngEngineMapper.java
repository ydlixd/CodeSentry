package com.codesentry.dao.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.codesentry.dao.entity.EngEngine;
import org.apache.ibatis.annotations.Mapper;

/**
 * 引擎注册（eng_engine）数据访问接口，继承 MyBatis-Plus BaseMapper 提供单表 CRUD 与分页查询。
 */
@Mapper
public interface EngEngineMapper extends BaseMapper<EngEngine> {
}
