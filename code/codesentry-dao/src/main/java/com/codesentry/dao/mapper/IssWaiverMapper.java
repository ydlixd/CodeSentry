package com.codesentry.dao.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.codesentry.dao.entity.IssWaiver;
import org.apache.ibatis.annotations.Mapper;

/**
 * 问题豁免（iss_waiver）数据访问接口，继承 MyBatis-Plus BaseMapper 提供单表 CRUD 与分页查询。
 */
@Mapper
public interface IssWaiverMapper extends BaseMapper<IssWaiver> {
}
