package com.codesentry.dao.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.codesentry.dao.entity.ScanTask;
import org.apache.ibatis.annotations.Mapper;

/**
 * 扫描任务定义（scan_task）数据访问接口，继承 MyBatis-Plus BaseMapper 提供单表 CRUD 与分页查询。
 */
@Mapper
public interface ScanTaskMapper extends BaseMapper<ScanTask> {
}
