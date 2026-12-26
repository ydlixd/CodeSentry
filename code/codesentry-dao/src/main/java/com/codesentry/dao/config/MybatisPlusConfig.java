package com.codesentry.dao.config;

import com.baomidou.mybatisplus.annotation.DbType;
import com.baomidou.mybatisplus.extension.plugins.MybatisPlusInterceptor;
import com.baomidou.mybatisplus.extension.plugins.inner.PaginationInnerInterceptor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * MyBatis-Plus 全局配置：注册分页插件与审计字段自动填充处理器。
 * <p>分页插件按 MySQL 方言生成 LIMIT 语句，单页上限 200 条，与接口规范一致；
 * 关闭溢出分页（页码越界返回空集而不是首页），避免越权翻页造成的数据误判。</p>
 */
@Configuration
public class MybatisPlusConfig {

    /** 单页最大条数，与《开发实现契约》分页上限 200 保持一致。 */
    private static final long MAX_PAGE_SIZE = 200L;

    /**
     * 注册 MyBatis-Plus 拦截器链：当前仅启用分页插件，逻辑删除由全局配置处理。
     */
    @Bean
    public MybatisPlusInterceptor mybatisPlusInterceptor() {
        MybatisPlusInterceptor interceptor = new MybatisPlusInterceptor();
        PaginationInnerInterceptor pagination = new PaginationInnerInterceptor(DbType.MYSQL);
        pagination.setMaxLimit(MAX_PAGE_SIZE);
        pagination.setOverflow(false);
        interceptor.addInnerInterceptor(pagination);
        return interceptor;
    }

    /**
     * 注册审计字段填充处理器，写库前自动填充创建人、创建时间、修改人、修改时间与逻辑删除标记。
     */
    @Bean
    public AuditMetaObjectHandler auditMetaObjectHandler() {
        return new AuditMetaObjectHandler();
    }
}
