package com.codesentry.service.sch.support;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.codesentry.dao.entity.ScanRun;
import com.codesentry.dao.entity.ScanTask;
import com.codesentry.dao.mapper.ScanRunMapper;
import com.codesentry.dao.mapper.ScanTaskMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Objects;

/**
 * 业务编号生成器：任务编号 T+yyyyMMdd+4 位序号，执行编号 R+yyyyMMdd+6 位序号。
 * <p>取当天已有编号的最大序号加一，保证同一天内单调递增且不与历史编号冲突。</p>
 */
@Component
@RequiredArgsConstructor
public class SerialNoService {

    /** 日期部分格式。 */
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("yyyyMMdd");

    /** 任务编号序号格式。 */
    private static final String TASK_SEQ_FORMAT = "%04d";

    /** 执行编号序号格式。 */
    private static final String RUN_SEQ_FORMAT = "%06d";

    private final ScanTaskMapper taskMapper;
    private final ScanRunMapper runMapper;

    /**
     * 生成当天下一个任务编号。
     */
    public String nextTaskNo() {
        String prefix = "T" + LocalDate.now().format(DAY);
        List<Object> values = taskMapper.selectObjs(new QueryWrapper<ScanTask>()
                .select("task_no").likeRight("task_no", prefix));
        return prefix + String.format(TASK_SEQ_FORMAT, maxSuffix(values, prefix) + 1);
    }

    /**
     * 生成当天下一个执行编号。
     */
    public String nextRunNo() {
        String prefix = "R" + LocalDate.now().format(DAY);
        List<Object> values = runMapper.selectObjs(new QueryWrapper<ScanRun>()
                .select("run_no").likeRight("run_no", prefix));
        return prefix + String.format(RUN_SEQ_FORMAT, maxSuffix(values, prefix) + 1);
    }

    /**
     * 计算已有编号中的最大序号，非数字后缀忽略。
     */
    private long maxSuffix(List<Object> values, String prefix) {
        long max = 0L;
        if (values == null) {
            return max;
        }
        for (Object value : values) {
            String text = Objects.toString(value, "");
            if (text.length() <= prefix.length() || !text.startsWith(prefix)) {
                continue;
            }
            try {
                max = Math.max(max, Long.parseLong(text.substring(prefix.length())));
            } catch (NumberFormatException ignored) { // codesentry:ignore CS-JAVA-QUALITY-007 CS-JAVA-QUALITY-017 —— 历史单号可能含非数字后缀，解析失败即忽略该条，属预期分支
                // 非标准编号直接跳过，不影响正常编号生成
            }
        }
        return max;
    }
}
