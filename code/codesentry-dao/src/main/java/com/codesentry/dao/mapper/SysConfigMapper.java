package com.codesentry.dao.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.codesentry.dao.entity.SysConfig;
import org.apache.ibatis.annotations.Mapper;

/**
 * 系统参数（sys_config）数据访问接口，继承 MyBatis-Plus BaseMapper 提供单表 CRUD 与分页查询。
 */
@Mapper
public interface SysConfigMapper extends BaseMapper<SysConfig> {
}
