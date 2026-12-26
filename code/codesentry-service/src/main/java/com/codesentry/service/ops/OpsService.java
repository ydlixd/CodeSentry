package com.codesentry.service.ops;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.codesentry.common.enums.Enums;
import com.codesentry.dao.entity.EngEngine;
import com.codesentry.dao.entity.ScanRun;
import com.codesentry.dao.mapper.EngEngineMapper;
import com.codesentry.dao.mapper.ScanRunMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.io.File;
import java.lang.management.ManagementFactory;
import java.lang.management.OperatingSystemMXBean;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * 运维服务：执行队列状态统计与等待时长、引擎列表与模拟状态、JVM/CPU/磁盘资源占用。
 * 引擎状态为模拟展示（数据库配置 + 按时间段派生），不执行真实进程探活。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class OpsService {

    /** 排队明细返回条数上限。 */
    private static final int WAITING_LIMIT = 10;
    /** 磁盘已用超过该百分比时标记告警。 */
    private static final double DISK_LOW_PERCENT = 90.0;
    /** 堆内存已用超过该百分比时标记告警。 */
    private static final double MEMORY_HIGH_PERCENT = 80.0;

    private final ScanRunMapper runMapper;
    private final EngEngineMapper engineMapper;

    /** 队列总览：按状态分组统计 + 排队明细 + 平均等待秒数。 */
    public OpsViews.QueueView queue() {
        Map<String, Long> counts = new LinkedHashMap<>();
        for (Enums.RunStatus status : Enums.RunStatus.values()) {
            counts.put(status.name(), 0L);
        }
        List<Map<String, Object>> rows = runMapper.selectMaps(Wrappers.query(ScanRun.class)
                .select("status", "COUNT(*) AS cnt").groupBy("status"));
        for (Map<String, Object> row : rows) {
            String status = String.valueOf(row.get("status"));
            Object cnt = row.get("cnt");
            counts.put(status, cnt instanceof Number number ? number.longValue() : 0L);
        }
        List<OpsViews.StatusCount> statusCounts = new ArrayList<>();
        counts.forEach((status, count) -> statusCounts.add(new OpsViews.StatusCount(status, count)));
        LocalDateTime now = LocalDateTime.now();
        List<ScanRun> queued = runMapper.selectList(Wrappers.lambdaQuery(ScanRun.class)
                .eq(ScanRun::getStatus, Enums.RunStatus.QUEUED.name())
                .orderByAsc(ScanRun::getQueuedAt)
                .last("LIMIT " + WAITING_LIMIT));
        List<OpsViews.WaitingRun> waiting = new ArrayList<>();
        for (ScanRun run : queued) {
            long waitSeconds = run.getQueuedAt() == null ? 0L
                    : Math.max(0L, Duration.between(run.getQueuedAt(), now).getSeconds());
            waiting.add(new OpsViews.WaitingRun(run.getId(), run.getRunNo(), run.getProjectId(), run.getStatus(),
                    run.getQueuedAt(), waitSeconds));
        }
        Long avgWaitSeconds = averageWaitSeconds();
        long queuedCount = counts.getOrDefault(Enums.RunStatus.QUEUED.name(), 0L);
        long runningCount = counts.getOrDefault(Enums.RunStatus.RUNNING.name(), 0L);
        return new OpsViews.QueueView(statusCounts, queuedCount, runningCount, avgWaitSeconds, waiting);
    }

    /** 引擎列表：数据库注册信息 + 模拟的运行状态与延迟。 */
    public List<OpsViews.EngineView> engines() {
        List<EngEngine> engines = engineMapper.selectList(null);
        int slot = LocalDateTime.now().getHour() + LocalDateTime.now().getMinute() / 5;
        List<OpsViews.EngineView> views = new ArrayList<>(engines.size());
        for (EngEngine engine : engines) {
            int seed = Math.abs(Objects.hash(engine.getEngineCode(), slot));
            String health = StringUtils.hasText(engine.getHealthStatus()) ? engine.getHealthStatus() : "UP";
            views.add(new OpsViews.EngineView(engine.getId(), engine.getEngineCode(), engine.getName(),
                    engine.getEngineType(), engine.getLanguageScope(), engine.getRuntime(), health,
                    engine.getTimeoutSeconds(), engine.getCpuLimit(), engine.getMemLimitMb(), true,
                    seed % 4, 20 + seed % 180));
        }
        return views;
    }

    /** 资源总览：JVM 堆、CPU、磁盘与线程信息。 */
    public OpsViews.ResourceView resources() {
        Runtime runtime = Runtime.getRuntime();
        long max = runtime.maxMemory();
        long committed = runtime.totalMemory();
        long used = committed - runtime.freeMemory();
        double heapPercent = max > 0 ? round(used * 100.0 / max) : 0.0;
        OpsViews.HeapView heap = new OpsViews.HeapView(used, committed, max, heapPercent);

        OperatingSystemMXBean os = ManagementFactory.getOperatingSystemMXBean();
        double systemCpu = -1.0;
        double processCpu = -1.0;
        if (os instanceof com.sun.management.OperatingSystemMXBean sun) {
            systemCpu = percentOf(sun.getCpuLoad());
            processCpu = percentOf(sun.getProcessCpuLoad());
        }
        double loadAverage = os.getSystemLoadAverage();
        OpsViews.CpuView cpu = new OpsViews.CpuView(systemCpu, processCpu,
                loadAverage < 0 ? 0.0 : round(loadAverage), os.getAvailableProcessors());

        File disk = new File(System.getProperty("user.dir", "."));
        long totalBytes = disk.getTotalSpace();
        long usableBytes = disk.getUsableSpace();
        double diskPercent = totalBytes > 0 ? round((totalBytes - usableBytes) * 100.0 / totalBytes) : 0.0;
        OpsViews.DiskView diskView = new OpsViews.DiskView(disk.getAbsolutePath(), totalBytes, usableBytes, diskPercent);

        OpsViews.JvmView jvm = new OpsViews.JvmView(ManagementFactory.getRuntimeMXBean().getUptime() / 1000,
                ManagementFactory.getThreadMXBean().getThreadCount(), System.getProperty("java.version", "-"));
        boolean diskLow = diskPercent >= DISK_LOW_PERCENT;
        boolean memoryHigh = heapPercent >= MEMORY_HIGH_PERCENT;
        if (diskLow) {
            log.warn("磁盘使用率 {}% 超过告警阈值 {}%", diskPercent, DISK_LOW_PERCENT);
        }
        return new OpsViews.ResourceView(heap, cpu, diskView, jvm, diskLow, memoryHigh);
    }

    private Long averageWaitSeconds() {
        List<Object> values = runMapper.selectObjs(Wrappers.query(ScanRun.class)
                .select("AVG(TIMESTAMPDIFF(SECOND, queued_at, NOW())) AS avg_wait")
                .eq("status", Enums.RunStatus.QUEUED.name()));
        if (values == null || values.isEmpty() || values.get(0) == null) {
            return 0L;
        }
        return Math.round(((Number) values.get(0)).doubleValue());
    }

    private static double percentOf(double ratio) {
        return Double.isNaN(ratio) || ratio < 0 ? -1.0 : round(ratio * 100.0);
    }

    private static double round(double value) {
        return Math.round(value * 10.0) / 10.0;
    }
}
