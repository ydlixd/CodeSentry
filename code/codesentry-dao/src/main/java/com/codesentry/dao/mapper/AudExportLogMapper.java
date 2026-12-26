package com.codesentry.dao.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.codesentry.dao.entity.AudExportLog;
import org.apache.ibatis.annotations.Mapper;

/**
 * 审计材料导出（aud_export_log）数据访问接口，继承 MyBatis-Plus BaseMapper 提供单表 CRUD 与分页查询。
 */
@Mapper
public interface AudExportLogMapper extends BaseMapper<AudExportLog> {
}
