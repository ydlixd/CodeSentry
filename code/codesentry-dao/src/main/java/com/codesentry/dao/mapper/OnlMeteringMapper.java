package com.codesentry.dao.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.codesentry.dao.entity.OnlMetering;
import org.apache.ibatis.annotations.Mapper;

/**
 * 在线计量（onl_metering）数据访问接口，继承 MyBatis-Plus BaseMapper 提供单表 CRUD 与分页查询。
 */
@Mapper
public interface OnlMeteringMapper extends BaseMapper<OnlMetering> {
}
