package com.codesentry.dao.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.codesentry.dao.entity.RptProjectDaily;
import org.apache.ibatis.annotations.Mapper;

/**
 * 项目日聚合（rpt_project_daily）数据访问接口，继承 MyBatis-Plus BaseMapper 提供单表 CRUD 与分页查询。
 */
@Mapper
public interface RptProjectDailyMapper extends BaseMapper<RptProjectDaily> {
}
