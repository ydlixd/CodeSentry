package com.codesentry.dao.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.codesentry.dao.entity.RepoRepository;
import org.apache.ibatis.annotations.Mapper;

/**
 * 代码仓库（repo_repository）数据访问接口，继承 MyBatis-Plus BaseMapper 提供单表 CRUD 与分页查询。
 */
@Mapper
public interface RepoRepositoryMapper extends BaseMapper<RepoRepository> {
}
