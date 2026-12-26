package com.codesentry.service.det;

import com.codesentry.dao.entity.ScanRun;
import com.codesentry.dao.entity.ScanRunStage;
import com.codesentry.dao.mapper.ScanRunStageMapper;
import com.codesentry.common.util.IdGen;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 执行阶段记录器：为每次扫描写入 PULL/PARSE/LANGUAGE/ENGINE/NORMALIZE/GATE/REPORT 七阶段记录，
 * 并负责运行中状态、耗时与明细的更新，供任务详情页展示扫描进度。
 */
@Service
@RequiredArgsConstructor
public class ScanRunStageRecorder {

    /** 拉取阶段。 */
    public static final String STAGE_PULL = "PULL";

    /** 文件解析阶段。 */
    public static final String STAGE_PARSE = "PARSE";

    /** 语言识别阶段。 */
    public static final String STAGE_LANGUAGE = "LANGUAGE";

    /** 引擎检测阶段。 */
    public static final String STAGE_ENGINE = "ENGINE";

    /** 结果归一化阶段。 */
    public static final String STAGE_NORMALIZE = "NORMALIZE";

    /** 门禁判定阶段。 */
    public static final String STAGE_GATE = "GATE";

    /** 报表生成阶段。 */
    public static final String STAGE_REPORT = "REPORT";

    /** 阶段定义，顺序即展示顺序。 */
    private static final List<StageDef> STAGES = List.of(
            new StageDef(STAGE_PULL, "拉取代码"),
            new StageDef(STAGE_PARSE, "文件解析"),
            new StageDef(STAGE_LANGUAGE, "语言识别"),
            new StageDef(STAGE_ENGINE, "引擎检测"),
            new StageDef(STAGE_NORMALIZE, "结果归一化"),
            new StageDef(STAGE_GATE, "门禁判定"),
            new StageDef(STAGE_REPORT, "报表生成"));

    private final ScanRunStageMapper stageMapper;

    /** 初始化七阶段记录（状态 QUEUED），返回按阶段编码索引的阶段对象。 */
    public Map<String, ScanRunStage> init(ScanRun run) {
        Map<String, ScanRunStage> stages = new LinkedHashMap<>();
        int seq = 1;
        for (StageDef def : STAGES) {
            ScanRunStage stage = new ScanRunStage();
            stage.setId(IdGen.nextId());
            stage.setRunId(run.getId());
            stage.setProjectId(run.getProjectId());
            stage.setStageCode(def.code());
            stage.setStageName(def.name());
            stage.setSeqNo(seq++);
            stage.setStatus("QUEUED");
            stage.setProgress(0);
            stageMapper.insert(stage);
            stages.put(def.code(), stage);
        }
        return stages;
    }

    /** 标记阶段开始。 */
    public void start(Map<String, ScanRunStage> stages, String code) {
        ScanRunStage stage = stages.get(code);
        if (stage == null) {
            return;
        }
        stage.setStatus("RUNNING");
        stage.setProgress(10);
        stage.setStartedAt(LocalDateTime.now());
        stageMapper.updateById(stage);
    }

    /** 标记阶段成功并写入明细。 */
    public void finish(Map<String, ScanRunStage> stages, String code, String detailJson) {
        ScanRunStage stage = stages.get(code);
        if (stage == null) {
            return;
        }
        LocalDateTime now = LocalDateTime.now();
        stage.setStatus("SUCCESS");
        stage.setProgress(100);
        stage.setFinishedAt(now);
        stage.setCostMs(costMs(stage.getStartedAt(), now));
        stage.setDetailJson(detailJson);
        stageMapper.updateById(stage);
    }

    /** 标记阶段跳过。 */
    public void skip(Map<String, ScanRunStage> stages, String code, String reason) {
        ScanRunStage stage = stages.get(code);
        if (stage == null) {
            return;
        }
        LocalDateTime now = LocalDateTime.now();
        stage.setStatus("SKIPPED");
        stage.setProgress(100);
        if (stage.getStartedAt() == null) {
            stage.setStartedAt(now);
        }
        stage.setFinishedAt(now);
        stage.setCostMs(costMs(stage.getStartedAt(), now));
        stage.setErrorMsg(reason);
        stageMapper.updateById(stage);
    }

    /** 标记阶段失败。 */
    public void fail(Map<String, ScanRunStage> stages, String code, String errorMsg) {
        ScanRunStage stage = stages.get(code);
        if (stage == null) {
            return;
        }
        LocalDateTime now = LocalDateTime.now();
        stage.setStatus("FAILED");
        stage.setFinishedAt(now);
        if (stage.getStartedAt() == null) {
            stage.setStartedAt(now);
        }
        stage.setCostMs(costMs(stage.getStartedAt(), now));
        stage.setErrorMsg(truncate(errorMsg));
        stageMapper.updateById(stage);
    }

    /** 把失败阶段之后的未完成阶段统一标记为跳过。 */
    public void skipAfter(Map<String, ScanRunStage> stages, String failedCode, String reason) {
        List<String> codes = new ArrayList<>(stages.keySet());
        int index = codes.indexOf(failedCode);
        if (index < 0) {
            return;
        }
        for (int i = index + 1; i < codes.size(); i++) {
            ScanRunStage stage = stages.get(codes.get(i));
            if (stage != null && ("QUEUED".equals(stage.getStatus()) || "RUNNING".equals(stage.getStatus()))) {
                skip(stages, codes.get(i), reason);
            }
        }
    }

    /** 清理执行记录的历史阶段，用于重试前重置展示数据。 */
    public void clear(Long runId) {
        stageMapper.delete(new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<ScanRunStage>()
                .eq(ScanRunStage::getRunId, runId));
    }

    /** 计算阶段耗时毫秒。 */
    private int costMs(LocalDateTime start, LocalDateTime end) {        if (start == null || end == null) {
            return 0;
        }
        long millis = Duration.between(start, end).toMillis();
        return (int) Math.max(0, millis);
    }

    /** 错误信息截断到 1024 字符，与表字段长度一致。 */
    private String truncate(String message) {
        if (message == null) {
            return null;
        }
        String text = message.length() > 1000 ? message.substring(0, 1000) : message;
        return text;
    }

    /** 阶段定义。 */
    private record StageDef(String code, String name) {
    }
}
