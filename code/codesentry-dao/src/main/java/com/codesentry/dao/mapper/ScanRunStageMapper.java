package com.codesentry.dao.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.codesentry.dao.entity.ScanRunStage;
import org.apache.ibatis.annotations.Mapper;

/**
 * 执行阶段（scan_run_stage）数据访问接口，继承 MyBatis-Plus BaseMapper 提供单表 CRUD 与分页查询。
 */
@Mapper
public interface ScanRunStageMapper extends BaseMapper<ScanRunStage> {
}
