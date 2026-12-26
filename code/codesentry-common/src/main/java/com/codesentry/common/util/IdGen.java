package com.codesentry.common.util;

import java.net.InetAddress;
import java.net.NetworkInterface;
import java.time.Instant;

/**
 * 雪花 ID 生成器：41 位时间戳 + 10 位机器 + 12 位序列。
 * 主键由应用侧生成，符合《详细设计文档》"不使用自增"的约定。
 */
public final class IdGen {

    private static final long EPOCH = 1704067200000L; // 2024-01-01T00:00:00Z
    private static final long WORKER_BITS = 10L;
    private static final long SEQ_BITS = 12L;
    private static final long MAX_WORKER = ~(-1L << WORKER_BITS);
    private static final long MAX_SEQ = ~(-1L << SEQ_BITS);
    private static final long WORKER_SHIFT = SEQ_BITS;
    private static final long TS_SHIFT = SEQ_BITS + WORKER_BITS;

    private static final long WORKER_ID = resolveWorkerId();
    private static long lastTs = -1L;
    private static long seq = 0L;

    private IdGen() {
    }

    private static long resolveWorkerId() {
        try {
            String host = InetAddress.getLocalHost().getHostName();
            NetworkInterface nic = NetworkInterface.getByInetAddress(InetAddress.getLocalHost());
            byte[] mac = nic == null ? null : nic.getHardwareAddress();
            long h = host == null ? 0 : host.hashCode();
            if (mac != null) {
                for (byte b : mac) {
                    h = h * 31 + b;
                }
            }
            return Math.abs(h) % (MAX_WORKER + 1);
        } catch (Exception e) {
            return Thread.currentThread().getId() % (MAX_WORKER + 1);
        }
    }

    public static synchronized long nextId() {
        long ts = Instant.now().toEpochMilli();
        if (ts < lastTs) {
            ts = lastTs;
        }
        if (ts == lastTs) {
            seq = (seq + 1) & MAX_SEQ;
            if (seq == 0) {
                while (ts <= lastTs) {
                    ts = Instant.now().toEpochMilli();
                }
            }
        } else {
            seq = 0;
        }
        lastTs = ts;
        return ((ts - EPOCH) << TS_SHIFT) | (WORKER_ID << WORKER_SHIFT) | seq;
    }

    public static String nextIdStr() {
        return Long.toString(nextId());
    }
}
