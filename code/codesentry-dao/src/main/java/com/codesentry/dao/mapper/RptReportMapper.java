package com.codesentry.dao.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.codesentry.dao.entity.RptReport;
import org.apache.ibatis.annotations.Mapper;

/**
 * 报表任务（rpt_report）数据访问接口，继承 MyBatis-Plus BaseMapper 提供单表 CRUD 与分页查询。
 */
@Mapper
public interface RptReportMapper extends BaseMapper<RptReport> {
}
