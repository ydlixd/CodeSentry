package com.codesentry.dao.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.codesentry.dao.entity.ScanArtifact;
import org.apache.ibatis.annotations.Mapper;

/**
 * 源码包与中间产物（scan_artifact）数据访问接口，继承 MyBatis-Plus BaseMapper 提供单表 CRUD 与分页查询。
 */
@Mapper
public interface ScanArtifactMapper extends BaseMapper<ScanArtifact> {
}
