package com.codesentry.dao.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.codesentry.dao.entity.SysUserPref;
import org.apache.ibatis.annotations.Mapper;

/**
 * 用户界面偏好（sys_user_pref）数据访问接口，继承 MyBatis-Plus BaseMapper 提供单表 CRUD 与分页查询。
 */
@Mapper
public interface SysUserPrefMapper extends BaseMapper<SysUserPref> {
}
