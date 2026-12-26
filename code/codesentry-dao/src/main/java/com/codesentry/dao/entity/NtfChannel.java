package com.codesentry.dao.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.codesentry.common.base.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 通知渠道实体，对应表 ntf_channel。
 * <p>主键与审计字段（created_by/created_at/updated_by/updated_at/deleted）继承自 com.codesentry.common.base.BaseEntity，由 MyBatis-Plus 自动填充。</p>
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("ntf_channel")
public class NtfChannel extends BaseEntity {

    /** 渠道编码，如 NTF-INBOX */
    private String channelCode;

    /** 渠道名称 */
    private String channelName;

    /** 渠道类型 INBOX/EMAIL/WEBHOOK/DINGTALK/WECHAT_WORK/FEISHU */
    private String channelType;

    /** 所属项目，空为全局可用 */
    private Long projectId;

    /** 连接配置，敏感值 AES-256-GCM 加密后存放 */
    private String configJson;

    /** 消息模板，含 subject/body/字段占位符 */
    private String templateJson;

    /** 1 该类型默认渠道 */
    private Integer isDefault;

    /** 1 启用 0 停用 */
    private Integer status;

    /** 备注 */
    private String remark;
}
