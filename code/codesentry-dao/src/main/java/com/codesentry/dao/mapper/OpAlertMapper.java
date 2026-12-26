package com.codesentry.dao.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.codesentry.dao.entity.OpAlert;
import org.apache.ibatis.annotations.Mapper;

/**
 * 运维告警（op_alert）数据访问接口，继承 MyBatis-Plus BaseMapper 提供单表 CRUD 与分页查询。
 */
@Mapper
public interface OpAlertMapper extends BaseMapper<OpAlert> {
}
