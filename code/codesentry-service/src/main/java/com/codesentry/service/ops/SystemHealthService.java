package com.codesentry.service.ops;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import javax.sql.DataSource;
import java.lang.management.ManagementFactory;
import java.lang.management.RuntimeMXBean;
import java.sql.Connection;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;

/**
 * 系统健康检查（匿名可访问）：返回版本、启动时间、运行时长与数据库连通性。
 * 数据库不可用时仍返回 200 与 DEGRADED，避免探活因依赖故障被误判为服务宕机。
 */
@Slf4j
@Service
public class SystemHealthService {

    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final String DEFAULT_VERSION = "1.0.0";

    private final DataSource dataSource;

    public SystemHealthService(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    /** 执行健康检查。 */
    public OpsViews.HealthView health() {
        long begin = System.nanoTime();
        boolean connected = false;
        String product = "unknown";
        try (Connection connection = dataSource.getConnection()) {
            connected = connection.isValid(2);
            product = connection.getMetaData().getDatabaseProductName() + " "
                    + connection.getMetaData().getDatabaseProductVersion();
        } catch (Exception e) {
            log.warn("数据库连通性检查失败：{}", e.getMessage());
        }
        long latencyMs = (System.nanoTime() - begin) / 1_000_000L;
        RuntimeMXBean runtime = ManagementFactory.getRuntimeMXBean();
        String startedAt = TIME_FMT.format(LocalDateTime.ofInstant(Instant.ofEpochMilli(runtime.getStartTime()),
                ZoneId.systemDefault()));
        OpsViews.DatabaseHealth database = new OpsViews.DatabaseHealth(connected, latencyMs, product);
        return new OpsViews.HealthView(connected ? "UP" : "DEGRADED", version(), startedAt,
                runtime.getUptime() / 1000, database);
    }

    /** 版本号：优先取构建清单中的实现版本，缺失时回退固定版本。 */
    private String version() {
        Package current = SystemHealthService.class.getPackage();
        String version = current == null ? null : current.getImplementationVersion();
        return version == null || version.isBlank() ? DEFAULT_VERSION : version;
    }
}
