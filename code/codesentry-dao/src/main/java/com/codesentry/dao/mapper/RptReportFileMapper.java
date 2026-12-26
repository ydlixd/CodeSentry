package com.codesentry.dao.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.codesentry.dao.entity.RptReportFile;
import org.apache.ibatis.annotations.Mapper;

/**
 * 报表文件（rpt_report_file）数据访问接口，继承 MyBatis-Plus BaseMapper 提供单表 CRUD 与分页查询。
 */
@Mapper
public interface RptReportFileMapper extends BaseMapper<RptReportFile> {
}
