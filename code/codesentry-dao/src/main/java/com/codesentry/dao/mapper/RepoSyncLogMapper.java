package com.codesentry.dao.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.codesentry.dao.entity.RepoSyncLog;
import org.apache.ibatis.annotations.Mapper;

/**
 * 仓库同步记录（repo_sync_log）数据访问接口，继承 MyBatis-Plus BaseMapper 提供单表 CRUD 与分页查询。
 */
@Mapper
public interface RepoSyncLogMapper extends BaseMapper<RepoSyncLog> {
}
