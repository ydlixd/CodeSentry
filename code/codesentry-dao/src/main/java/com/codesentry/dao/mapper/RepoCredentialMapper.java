package com.codesentry.dao.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.codesentry.dao.entity.RepoCredential;
import org.apache.ibatis.annotations.Mapper;

/**
 * 仓库凭证（repo_credential）数据访问接口，继承 MyBatis-Plus BaseMapper 提供单表 CRUD 与分页查询。
 */
@Mapper
public interface RepoCredentialMapper extends BaseMapper<RepoCredential> {
}
