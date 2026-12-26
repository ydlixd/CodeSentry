package com.codesentry.dao.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.codesentry.dao.entity.ScanRunFile;
import org.apache.ibatis.annotations.Mapper;

/**
 * 执行文件明细（scan_run_file）数据访问接口，继承 MyBatis-Plus BaseMapper 提供单表 CRUD 与分页查询。
 */
@Mapper
public interface ScanRunFileMapper extends BaseMapper<ScanRunFile> {
}
