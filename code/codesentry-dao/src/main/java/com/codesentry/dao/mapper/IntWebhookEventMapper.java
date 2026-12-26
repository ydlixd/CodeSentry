package com.codesentry.dao.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.codesentry.dao.entity.IntWebhookEvent;
import org.apache.ibatis.annotations.Mapper;

/**
 * Webhook 事件（int_webhook_event）数据访问接口，继承 MyBatis-Plus BaseMapper 提供单表 CRUD 与分页查询。
 */
@Mapper
public interface IntWebhookEventMapper extends BaseMapper<IntWebhookEvent> {
}
