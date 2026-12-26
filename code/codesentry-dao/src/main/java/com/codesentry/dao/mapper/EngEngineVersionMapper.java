package com.codesentry.dao.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.codesentry.dao.entity.EngEngineVersion;
import org.apache.ibatis.annotations.Mapper;

/**
 * 引擎版本（eng_engine_version）数据访问接口，继承 MyBatis-Plus BaseMapper 提供单表 CRUD 与分页查询。
 */
@Mapper
public interface EngEngineVersionMapper extends BaseMapper<EngEngineVersion> {
}
