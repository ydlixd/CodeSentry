package com.codesentry.dao.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.codesentry.dao.entity.RptTemplate;
import org.apache.ibatis.annotations.Mapper;

/**
 * 报表模板（rpt_template）数据访问接口，继承 MyBatis-Plus BaseMapper 提供单表 CRUD 与分页查询。
 */
@Mapper
public interface RptTemplateMapper extends BaseMapper<RptTemplate> {
}
