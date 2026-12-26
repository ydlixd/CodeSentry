package com.codesentry.dao.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.codesentry.dao.entity.AudResultEvent;
import org.apache.ibatis.annotations.Mapper;

/**
 * 结果审计事件（aud_result_event）数据访问接口，继承 MyBatis-Plus BaseMapper 提供单表 CRUD 与分页查询。
 */
@Mapper
public interface AudResultEventMapper extends BaseMapper<AudResultEvent> {
}
