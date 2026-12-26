package com.codesentry.service.det;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.codesentry.common.api.PageResult;
import com.codesentry.common.error.BizException;
import com.codesentry.dao.entity.ScanRun;
import com.codesentry.dao.entity.ScanRunFile;
import com.codesentry.dao.entity.ScanRunStage;
import com.codesentry.dao.mapper.ScanRunFileMapper;
import com.codesentry.dao.mapper.ScanRunMapper;
import com.codesentry.dao.mapper.ScanRunStageMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * 检测执行查询服务：提供执行记录、七阶段进度与文件明细的只读查询，供任务详情页展示。
 */
@Service
@RequiredArgsConstructor
public class DetRunService {

    private final ScanRunMapper scanRunMapper;
    private final ScanRunStageMapper scanRunStageMapper;
    private final ScanRunFileMapper scanRunFileMapper;

    /** 查询执行记录，不存在时抛 CS-SYS-1002。 */
    public ScanRun run(Long runId) {
        ScanRun run = scanRunMapper.selectById(runId);
        if (run == null) {
            throw BizException.notFound("扫描执行记录");
        }
        return run;
    }

    /** 查询执行记录的全部阶段，按阶段顺序升序。 */
    public List<ScanRunStage> stages(Long runId) {
        run(runId);
        return scanRunStageMapper.selectList(new LambdaQueryWrapper<ScanRunStage>()
                .eq(ScanRunStage::getRunId, runId)
                .orderByAsc(ScanRunStage::getSeqNo));
    }

    /** 分页查询执行文件明细，支持状态与路径关键字过滤。 */
    public PageResult<ScanRunFile> files(Long runId, String status, String keyword, int page, int size) {
        run(runId);
        LambdaQueryWrapper<ScanRunFile> wrapper = new LambdaQueryWrapper<ScanRunFile>()
                .eq(ScanRunFile::getRunId, runId)
                .eq(status != null && !status.isBlank(), ScanRunFile::getStatus,
                        status == null ? null : status.trim())
                .like(keyword != null && !keyword.isBlank(), ScanRunFile::getFilePath,
                        keyword == null ? null : keyword.trim())
                .orderByAsc(ScanRunFile::getFilePath);
        Page<ScanRunFile> paged = scanRunFileMapper.selectPage(
                new Page<>(Math.max(page, 1), clampSize(size)), wrapper);
        return PageResult.of(paged.getTotal(), (int) paged.getCurrent(), (int) paged.getSize(),
                paged.getRecords());
    }

    /** 每页条数兜底。 */
    private int clampSize(int size) {
        if (size < 1) {
            return 20;
        }
        return Math.min(size, 200);
    }
}
