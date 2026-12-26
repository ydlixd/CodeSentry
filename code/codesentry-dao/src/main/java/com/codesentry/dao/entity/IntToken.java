package com.codesentry.dao.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.codesentry.common.base.BaseEntity;
import java.time.LocalDateTime;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 集成访问令牌实体，对应表 int_token。
 * <p>主键与审计字段（created_by/created_at/updated_by/updated_at/deleted）继承自 com.codesentry.common.base.BaseEntity，由 MyBatis-Plus 自动填充。</p>
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("int_token")
public class IntToken extends BaseEntity {

    /** 所属项目 */
    private Long projectId;

    /** 令牌名称，用于识别调用方 */
    private String tokenName;

    /** 令牌前 6 位，用于界面识别 */
    private String tokenPrefix;

    /** 令牌 SHA-256 摘要 */
    private String tokenHash;

    /** 授权范围，逗号分隔 */
    private String scopes;

    /** 每秒请求上限 */
    private Integer rateLimit;

    /** 过期时间，空为永久 */
    private LocalDateTime expireAt;

    /** 最近使用时间 */
    private LocalDateTime lastUsedAt;

    /** 1 有效 0 吊销 */
    private Integer status;
}
