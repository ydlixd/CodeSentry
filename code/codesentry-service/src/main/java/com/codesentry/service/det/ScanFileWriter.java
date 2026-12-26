package com.codesentry.service.det;

import com.codesentry.dao.entity.ScanRunFile;
import com.codesentry.dao.mapper.ScanRunFileMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * 执行文件明细写入器：分批写入 scan_run_file，记录每个文件的哈希、语言、行数与命中数。
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class ScanFileWriter {

    /** 单个事务写入的最大行数。 */
    private static final int BATCH_SIZE = 200;

    private final ScanRunFileMapper scanRunFileMapper;

    /** 批量写入文件明细，返回写入条数。 */
    @Transactional(rollbackFor = Exception.class)
    public int writeAll(List<ScanRunFile> rows) {
        if (rows == null || rows.isEmpty()) {
            return 0;
        }
        int written = 0;
        for (int i = 0; i < rows.size(); i++) {
            scanRunFileMapper.insert(rows.get(i));
            written++;
            if (written % BATCH_SIZE == 0) {
                log.debug("执行文件明细已写入 {} 条", written);
            }
        }
        return written;
    }
}
