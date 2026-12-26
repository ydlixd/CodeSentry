package com.codesentry.dao.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.codesentry.dao.entity.NtfMessage;
import org.apache.ibatis.annotations.Mapper;

/**
 * 站内信（ntf_message）数据访问接口，继承 MyBatis-Plus BaseMapper 提供单表 CRUD 与分页查询。
 */
@Mapper
public interface NtfMessageMapper extends BaseMapper<NtfMessage> {
}
