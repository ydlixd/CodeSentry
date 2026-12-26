package com.codesentry.service.rpt;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.codesentry.common.error.BizException;
import com.codesentry.dao.entity.RptReport;
import com.codesentry.dao.entity.RptReportFile;
import com.codesentry.dao.mapper.RptReportFileMapper;
import com.codesentry.dao.mapper.RptReportMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 报表持久化：报表任务与报表文件的写操作，统一加事务，避免"任务已建、文件未落"的中间态被外部读到。
 */
@Component
@RequiredArgsConstructor
public class ReportStore {

    private static final DateTimeFormatter NO_DATE = DateTimeFormatter.BASIC_ISO_DATE;

    private final RptReportMapper reportMapper;
    private final RptReportFileMapper fileMapper;

    /** 生成当日唯一报表编号 P+yyyyMMdd+5 位序号，冲突时顺延重试。 */
    public String nextReportNo(LocalDate date) {
        String prefix = "P" + date.format(NO_DATE);
        for (int attempt = 0; attempt < 8; attempt++) {
            Long count = reportMapper.selectCount(Wrappers.lambdaQuery(RptReport.class)
                    .likeRight(RptReport::getReportNo, prefix));
            String candidate = prefix + String.format("%05d", (count == null ? 0L : count) + 1 + attempt);
            Long exists = reportMapper.selectCount(Wrappers.lambdaQuery(RptReport.class)
                    .eq(RptReport::getReportNo, candidate));
            if (exists == null || exists == 0) {
                return candidate;
            }
        }
        return prefix + String.format("%05d", ThreadLocalRandom.current().nextInt(1000, 99999));
    }

    /** 新建报表任务。 */
    @Transactional(rollbackFor = Exception.class)
    public RptReport create(RptReport report) {
        reportMapper.insert(report);
        return report;
    }

    /** 写入报表文件记录并返回落库后的实体。 */
    @Transactional(rollbackFor = Exception.class)
    public RptReportFile attachFile(RptReportFile file) {
        fileMapper.insert(file);
        return file;
    }

    /** 标记报表生成成功并绑定文件。 */
    @Transactional(rollbackFor = Exception.class)
    public void markSuccess(Long reportId, Long fileId, int rowCount) {
        RptReport report = requireReport(reportId);
        report.setStatus("SUCCESS");
        report.setProgress(100);
        report.setFileId(fileId);
        report.setFinishedAt(LocalDateTime.now());
        reportMapper.updateById(report);
    }

    /** 标记报表生成失败并记录原因（截断到 500 字符以匹配列宽）。 */
    @Transactional(rollbackFor = Exception.class)
    public void markFailed(Long reportId, String message) {
        RptReport report = reportMapper.selectById(reportId);
        if (report == null) {
            return;
        }
        report.setStatus("FAILED");
        report.setFinishedAt(LocalDateTime.now());
        String reason = message == null || message.isBlank() ? "报表生成失败" : message;
        report.setErrorMsg(reason.length() > 500 ? reason.substring(0, 500) : reason);
        reportMapper.updateById(report);
    }

    /** 下载计数 +1，用于报表使用情况统计。 */
    @Transactional(rollbackFor = Exception.class)
    public void touchDownload(Long fileId) {
        RptReportFile file = fileMapper.selectById(fileId);
        if (file == null) {
            return;
        }
        file.setDownloadCount((file.getDownloadCount() == null ? 0 : file.getDownloadCount()) + 1);
        fileMapper.updateById(file);
    }

    private RptReport requireReport(Long reportId) {
        RptReport report = reportMapper.selectById(reportId);
        if (report == null) {
            throw BizException.notFound("报表任务");
        }
        return report;
    }
}
