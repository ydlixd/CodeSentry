package com.codesentry.service.rpt;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.codesentry.common.util.IdGen;
import com.codesentry.dao.entity.RptProjectDaily;
import com.codesentry.dao.entity.SysProject;
import com.codesentry.dao.mapper.RptProjectDailyMapper;
import com.codesentry.dao.mapper.SysProjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.List;

/**
 * 日聚合落库器：把 {@link ProjectDailyStats} 的计算结果幂等写入 {@code rpt_project_daily}。
 * <p>独立成 Bean 是为了让定时任务与补数入口都经过 Spring 事务代理，
 * 避免同一个类内部自调用导致 {@code @Transactional} 失效。</p>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ProjectDailyWriter {

    private final SysProjectMapper projectMapper;
    private final RptProjectDailyMapper dailyMapper;
    private final ProjectDailyStats stats;

    /**
     * 重算指定日期全部未删除项目的日聚合，返回处理的项目数。
     *
     * @param date 统计日期，为空取当天
     * @return 处理的项目数
     */
    @Transactional(rollbackFor = Exception.class)
    public int aggregate(LocalDate date) {
        LocalDate statDate = date == null ? LocalDate.now() : date;
        List<SysProject> projects = projectMapper.selectList(Wrappers.lambdaQuery(SysProject.class)
                .orderByAsc(SysProject::getId));
        int handled = 0;
        for (SysProject project : projects) {
            upsert(project.getId(), statDate);
            handled++;
        }
        log.info("日聚合落库完成 statDate={} 项目数={}", statDate, handled);
        return handled;
    }

    /** 单项目幂等写入：同一 (project_id, stat_date) 已存在则更新，否则插入。 */
    private void upsert(Long projectId, LocalDate statDate) {
        DailyNumbers numbers = stats.compute(projectId, statDate);
        RptProjectDaily existing = dailyMapper.selectOne(Wrappers.lambdaQuery(RptProjectDaily.class)
                .eq(RptProjectDaily::getProjectId, projectId)
                .eq(RptProjectDaily::getStatDate, statDate)
                .last("LIMIT 1"));
        RptProjectDaily row = existing == null ? new RptProjectDaily() : existing;
        if (row.getId() == null) {
            row.setId(IdGen.nextId());
        }
        row.setProjectId(projectId);
        row.setStatDate(statDate);
        row.setNewCnt((int) numbers.newCount());
        row.setFixedCnt((int) numbers.fixed());
        row.setClosedCnt((int) numbers.closed());
        row.setOpenCnt((int) numbers.open());
        row.setCriticalCnt((int) numbers.critical());
        row.setHighCnt((int) numbers.high());
        row.setMediumCnt((int) numbers.medium());
        row.setLowCnt((int) numbers.low());
        row.setInfoCnt((int) numbers.info());
        row.setFalsePositive((int) numbers.falsePositive());
        row.setWaived((int) numbers.waived());
        row.setTotal((int) numbers.total());
        if (existing == null) {
            dailyMapper.insert(row);
        } else {
            dailyMapper.updateById(row);
        }
    }
}
