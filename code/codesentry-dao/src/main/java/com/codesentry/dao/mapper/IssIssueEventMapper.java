package com.codesentry.dao.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.codesentry.dao.entity.IssIssueEvent;
import org.apache.ibatis.annotations.Mapper;

/**
 * 问题流转事件（iss_issue_event）数据访问接口，继承 MyBatis-Plus BaseMapper 提供单表 CRUD 与分页查询。
 */
@Mapper
public interface IssIssueEventMapper extends BaseMapper<IssIssueEvent> {
}
