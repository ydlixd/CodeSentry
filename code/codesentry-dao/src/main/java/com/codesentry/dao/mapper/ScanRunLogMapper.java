package com.codesentry.dao.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.codesentry.dao.entity.ScanRunLog;
import org.apache.ibatis.annotations.Mapper;

/**
 * 扫描执行明细日志（scan_run_log）数据访问接口。
 */
@Mapper
public interface ScanRunLogMapper extends BaseMapper<ScanRunLog> {
}
