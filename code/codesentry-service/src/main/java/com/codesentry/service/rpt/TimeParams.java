package com.codesentry.service.rpt;

import com.codesentry.common.error.BizException;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/**
 * 时间参数解析工具：兼容 "yyyy-MM-dd HH:mm:ss"、"yyyy-MM-dd'T'HH:mm:ss" 与纯日期三种写法，
 * 空值返回 null，格式非法抛 CS-SYS-1001。供报表、审计、名单接口共用。
 */
public final class TimeParams {

    private static final DateTimeFormatter SPACE = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("yyyy-MM-dd");

    private TimeParams() {
    }

    /** 解析时间参数，空串或 null 返回 null。 */
    public static LocalDateTime parse(String value, String field) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String text = value.trim();
        try {
            if (text.length() == 10) {
                return LocalDate.parse(text, DATE).atStartOfDay();
            }
            return text.indexOf('T') > 0 ? LocalDateTime.parse(text) : LocalDateTime.parse(text, SPACE);
        } catch (Exception e) {
            throw BizException.invalid("时间参数 " + field + " 格式不正确，应为 yyyy-MM-dd HH:mm:ss 或 ISO-8601");
        }
    }
}
