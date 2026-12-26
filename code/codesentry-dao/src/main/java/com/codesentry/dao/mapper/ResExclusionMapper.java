package com.codesentry.dao.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.codesentry.dao.entity.ResExclusion;
import org.apache.ibatis.annotations.Mapper;

/**
 * 结果级黑白名单（res_exclusion）数据访问接口，继承 MyBatis-Plus BaseMapper 提供单表 CRUD 与分页查询。
 */
@Mapper
public interface ResExclusionMapper extends BaseMapper<ResExclusion> {
}
