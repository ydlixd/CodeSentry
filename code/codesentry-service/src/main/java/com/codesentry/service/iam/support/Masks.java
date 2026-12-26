package com.codesentry.service.iam.support;

/**
 * 敏感信息脱敏：邮箱与手机号在接口响应中只展示掩码，避免个人信息外泄。
 */
public final class Masks {

    private Masks() {
    }

    /**
     * 邮箱脱敏：保留首字符与域名，如 zhangsan@corp.com → z****@corp.com。
     */
    public static String email(String email) {
        if (email == null || email.isBlank()) {
            return email;
        }
        int at = email.indexOf('@');
        if (at <= 0) {
            return maskTail(email);
        }
        String local = email.substring(0, at);
        String keep = local.isEmpty() ? "" : local.substring(0, 1);
        return keep + "****" + email.substring(at);
    }

    /**
     * 手机号脱敏：保留前 3 位与后 4 位，如 13800001234 → 138****1234。
     */
    public static String phone(String phone) {
        if (phone == null || phone.isBlank()) {
            return phone;
        }
        String digits = phone.trim();
        if (digits.length() < 8) {
            return maskTail(digits);
        }
        return digits.substring(0, 3) + "****" + digits.substring(digits.length() - 4);
    }

    /** 兜底掩码：保留末 4 位。 */
    private static String maskTail(String value) {
        if (value.length() <= 4) {
            return "****";
        }
        return "****" + value.substring(value.length() - 4);
    }
}
