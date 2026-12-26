package com.codesentry;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * 码巡 CodeSentry 启动类。
 * 扫描范围覆盖 common / dao / service / api 四个包；Mapper 由 @MapperScan 统一注册。
 */
@SpringBootApplication(scanBasePackages = "com.codesentry")
@MapperScan("com.codesentry.dao.mapper")
@EnableAsync
@EnableScheduling
public class CodesentryApplication {

    public static void main(String[] args) {
        SpringApplication.run(CodesentryApplication.class, args);
    }
}
