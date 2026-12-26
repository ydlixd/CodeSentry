package com.codesentry.service.ops;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 运维视图集合：队列状态、引擎状态、资源占用与系统健康检查结果。
 */
public final class OpsViews {

    private OpsViews() {
    }

    /** 执行记录某状态的数量。 */
    public record StatusCount(String status, long count) {
    }

    /** 排队中的执行记录及其等待时长。 */
    public record WaitingRun(Long runId, String runNo, Long projectId, String status, LocalDateTime queuedAt,
                             long waitSeconds) {
    }

    /** 队列总览：各状态数量、排队/运行数、平均等待秒数与排队明细。 */
    public record QueueView(List<StatusCount> statusCounts, long queued, long running, Long avgWaitSeconds,
                            List<WaitingRun> waiting) {
    }

    /** 引擎列表项：数据库配置 + 模拟运行状态（simulated 恒为 true，标明非真实探活）。 */
    public record EngineView(Long id, String engineCode, String name, String engineType, String languageScope,
                             String runtime, String healthStatus, Integer timeoutSeconds, BigDecimal cpuLimit,
                             Integer memLimitMb, boolean simulated, int runningTasks, int latencyMs) {
    }

    /** JVM 堆内存占用（字节）。 */
    public record HeapView(long usedBytes, long committedBytes, long maxBytes, double usedPercent) {
    }

    /** CPU 占用：system/process 为百分比，-1 表示当前平台不提供；loadAverage 为系统 1 分钟负载。 */
    public record CpuView(double systemPercent, double processPercent, double loadAverage, int processors) {
    }

    /** 磁盘占用：path 为探测目录，usedPercent 为已用百分比。 */
    public record DiskView(String path, long totalBytes, long usableBytes, double usedPercent) {
    }

    /** JVM 运行信息。 */
    public record JvmView(long uptimeSeconds, int threadCount, String javaVersion) {
    }

    /** 资源总览：堆、CPU、磁盘与 JVM，附低磁盘/高内存告警标记。 */
    public record ResourceView(HeapView heap, CpuView cpu, DiskView disk, JvmView jvm, boolean diskLow,
                               boolean memoryHigh) {
    }

    /** 数据库连通性。 */
    public record DatabaseHealth(boolean connected, long latencyMs, String product) {
    }

    /** 健康检查结果：status 为 UP/DEGRADED，version 为构建版本，startedAt 为启动时间。 */
    public record HealthView(String status, String version, String startedAt, long uptimeSeconds,
                             DatabaseHealth database) {
    }
}
