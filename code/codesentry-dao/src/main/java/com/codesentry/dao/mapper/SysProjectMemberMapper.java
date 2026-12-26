package com.codesentry.dao.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.codesentry.dao.entity.SysProjectMember;
import org.apache.ibatis.annotations.Mapper;

/**
 * 项目成员（sys_project_member）数据访问接口，继承 MyBatis-Plus BaseMapper 提供单表 CRUD 与分页查询。
 */
@Mapper
public interface SysProjectMemberMapper extends BaseMapper<SysProjectMember> {
}
