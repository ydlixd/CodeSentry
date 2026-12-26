package com.codesentry.common.api;

import java.util.UUID;

/**
 * 请求链路 ID，写入响应体与日志。
 *
 * <p>add by ydlixd 20261210 原问题：ThreadLocal 变量已是 private static final（本身无"每实例一份"问题），
 * 但链路 ID 一旦在非请求线程（@Async、@Scheduled、自建线程池）上被写入就没有任何清理点，线程复用后会读到上一次的
 * traceId，导致日志与审计串号并让值长期滞留在池化线程上；现改为：显式区分"写线程上下文"（set/next）与"仅生成"（nextId），
 * 约定谁 set 谁在 finally 中 clear()，请求线程由 AuthContextFilter 统一清理。</p>
 */
public final class TraceIds {

    /** 每线程一份的链路 ID；必须与 {@link #clear()} 配对，避免线程池复用导致串号与内存滞留。 */
    private static final ThreadLocal<String> HOLDER = new ThreadLocal<>();

    private TraceIds() {
    }

    /** 写入当前线程链路 ID；调用方需保证在 finally 中调用 {@link #clear()}。 */
    public static void set(String traceId) {
        HOLDER.set(traceId);
    }

    /** 当前链路 ID，未设置时返回占位符 "-"。 */
    public static String current() {
        String id = HOLDER.get();
        return id == null ? "-" : id;
    }

    /**
     * 当前线程链路 ID，未设置时返回 null。
     * <p>add by ydlixd 20261210 供后台线程判断是否需要本地补一个 ID，避免像 {@link #current()} 那样把 "-" 当成有效值。</p>
     */
    public static String currentOrNull() {
        return HOLDER.get();
    }

    /** 生成新的链路 ID 并写入当前线程，返回该 ID。 */
    public static String next() {
        String id = nextId();
        HOLDER.set(id);
        return id;
    }

    /**
     * 生成链路 ID 但不写入 ThreadLocal。
     * <p>add by ydlixd 20261210 供 @Async / @Scheduled / 自建线程池等无请求上下文的线程使用，
     * 避免把值留在复用线程上造成串号。</p>
     */
    public static String nextId() {
        return UUID.randomUUID().toString().replace("-", "").substring(0, 16);
    }

    /** 清理当前线程链路 ID，必须在 finally 中调用。 */
    public static void clear() {
        HOLDER.remove();
    }
}
