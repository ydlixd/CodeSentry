package com.codesentry.service.det;

import com.codesentry.common.util.IdGen;
import com.codesentry.dao.entity.ScanRunLog;
import com.codesentry.dao.mapper.ScanRunLogMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 扫描执行日志写入器：把扫描过程中的关键步骤逐条落库，供详情页「执行日志」与日志下载使用。
 *
 * <p>设计约束：</p>
 * <ul>
 *   <li>写入失败只记应用日志，绝不影响扫描主流程；</li>
 *   <li>单次执行最多保留 {@link #MAX_LINES} 条，超出后写一条截断提示，避免超大仓库把日志表撑爆；</li>
 *   <li>顺序号按执行维度递增，保证展示顺序稳定。</li>
 * </ul>
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class ScanRunLogger {

    /** 单次执行最多记录的日志条数。 */
    private static final int MAX_LINES = 3000;

    /** 单条日志最大长度（与列宽一致）。 */
    private static final int MAX_MESSAGE = 1900;

    private final ScanRunLogMapper logMapper;

    /** runId → 顺序号。 */
    private final Map<Long, AtomicInteger> sequences = new ConcurrentHashMap<>();

    /** 本次执行已写入条数。 */
    private final Map<Long, Integer> counters = new ConcurrentHashMap<>();

    /** 信息级日志。 */
    public void info(Long runId, String stage, String message) {
        write(runId, stage, "INFO", message);
    }

    /** 警告级日志。 */
    public void warn(Long runId, String stage, String message) {
        write(runId, stage, "WARN", message);
    }

    /** 错误级日志。 */
    public void error(Long runId, String stage, String message) {
        write(runId, stage, "ERROR", message);
    }

    /** 带格式化参数的信息级日志。 */
    public void info(Long runId, String stage, String format, Object... args) {
        info(runId, stage, format(format, args));
    }

    /** 带格式化参数的警告级日志。 */
    public void warn(Long runId, String stage, String format, Object... args) {
        warn(runId, stage, format(format, args));
    }

    /** 写一条日志。 */
    public void write(Long runId, String stage, String level, String message) {
        if (runId == null || message == null || message.isBlank()) {
            return;
        }
        int count = counters.merge(runId, 1, Integer::sum);
        if (count > MAX_LINES) {
            if (count == MAX_LINES + 1) {
                persist(runId, stage, "WARN",
                        "日志条数已达上限 " + MAX_LINES + " 条，后续明细不再记录；完整过程请查看服务端日志");
            }
            return;
        }
        persist(runId, stage, level, message);
    }

    private void persist(Long runId, String stage, String level, String message) {
        try {
            ScanRunLog entity = new ScanRunLog();
            entity.setId(IdGen.nextId());
            entity.setRunId(runId);
            entity.setSeqNo(sequences.computeIfAbsent(runId, key -> new AtomicInteger()).incrementAndGet());
            entity.setStageCode(stage);
            entity.setLevel(level);
            entity.setMessage(message.length() > MAX_MESSAGE ? message.substring(0, MAX_MESSAGE) : message);
            entity.setLoggedAt(LocalDateTime.now());
            logMapper.insert(entity);
        } catch (RuntimeException e) {
            log.debug("执行日志写入失败 runId={}：{}", runId, e.getMessage());
        }
    }

    /** 执行结束后释放内存中的计数。 */
    public void clear(Long runId) {
        sequences.remove(runId);
        counters.remove(runId);
    }

    private static String format(String template, Object... args) {
        if (args == null || args.length == 0) {
            return template;
        }
        try {
            return String.format(template, args);
        } catch (RuntimeException e) {
            return template + " " + java.util.Arrays.toString(args);
        }
    }
}
