package com.codesentry.dao.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.codesentry.common.base.BaseEntity;
import java.math.BigDecimal;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 引擎注册实体，对应表 eng_engine。
 * <p>主键与审计字段（created_by/created_at/updated_by/updated_at/deleted）继承自 com.codesentry.common.base.BaseEntity，由 MyBatis-Plus 自动填充。</p>
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("eng_engine")
public class EngEngine extends BaseEntity {

    /** 引擎编码 semgrep/pmd/eslint/bandit/golangci/trivy/metric */
    private String engineCode;

    /** 引擎名称 */
    private String name;

    /** SAST/SCA/METRIC */
    private String engineType;

    /** 覆盖语言，逗号分隔 */
    private String languageScope;

    /** PROCESS/CONTAINER */
    private String runtime;

    /** 容器镜像地址，离线版为本地 tar */
    private String imageRef;

    /** 命令行模板，变量 {target}{outfile} */
    private String commandTpl;

    /** CPU 核数上限 */
    private BigDecimal cpuLimit;

    /** 内存上限 MB */
    private Integer memLimitMb;

    /** 单次执行超时 */
    private Integer timeoutSeconds;

    /** UP/DOWN/DEGRADED */
    private String healthStatus;
}
