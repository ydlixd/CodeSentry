package com.codesentry.service.rpt;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.LocalDate;

/**
 * 看板日聚合任务：每日 02:30 汇总当天各项目的等级/状态分布与新增数，写入 {@code rpt_project_daily}。
 * <p>cron 可通过配置 {@code codesentry.dashboard.aggregate-cron} 覆盖；
 * 同时提供 {@link #aggregate(LocalDate)} 供历史补数调用（幂等，可重复执行）。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ProjectDailyAggregator {

    private final ProjectDailyWriter writer;

    /**
     * 定时入口：聚合当天数据。任务异常只记录日志，不向调度线程抛出，避免影响后续调度。
     */
    @Scheduled(cron = "${codesentry.dashboard.aggregate-cron:0 30 2 * * ?}")
    public void scheduledAggregate() {
        LocalDate today = LocalDate.now();
        try {
            int projects = writer.aggregate(today);
            log.info("看板日聚合任务完成 statDate={} 项目数={}", today, projects);
        } catch (RuntimeException e) {
            log.error("看板日聚合任务失败 statDate={}", today, e);
        }
    }

    /**
     * 补数入口：按指定日期重算全部未删除项目的日聚合。
     *
     * @param date 统计日期，为空取当天
     * @return 处理的项目数
     */
    public int aggregate(LocalDate date) {
        return writer.aggregate(date == null ? LocalDate.now() : date);
    }
}
