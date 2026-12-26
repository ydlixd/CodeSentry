package com.codesentry.common.enums;

import java.util.Arrays;

/** 全局枚举集合：取值与《共享设计基线》第 6 节完全一致，禁止在其他模块另立枚举。 */
public final class Enums {

    private Enums() {
    }

    public enum Severity {
        CRITICAL, HIGH, MEDIUM, LOW, INFO;

        public static boolean valid(String v) {
            return v != null && Arrays.stream(values()).anyMatch(e -> e.name().equalsIgnoreCase(v));
        }

        public int weight() {
            switch (this) {
                case CRITICAL: return 5;
                case HIGH: return 4;
                case MEDIUM: return 3;
                case LOW: return 2;
                default: return 1;
            }
        }
    }

    public enum IssueStatus {
        OPEN, FIXED, CLOSED, REOPENED, FALSE_POSITIVE, WAIVED
    }

    public enum RunStatus {
        QUEUED, RUNNING, SUCCESS, FAILED, TIMEOUT, CANCELED
    }

    public enum TriggerType {
        MANUAL, COMMIT, SCHEDULE, PIPELINE
    }

    public enum ScanScope {
        INCREMENTAL, FULL
    }

    public enum GateResult {
        PASS, BLOCK, WARN, NOT_READY
    }

    public enum Category {
        STYLE, QUALITY, SECURITY, DEPEND, SECRET
    }

    public enum Language {
        JAVA, JAVASCRIPT, TYPESCRIPT, PYTHON, GO, CPP, SQL, SHELL, OTHER
    }

    public enum ReportType {
        PATROL, QUALITY, AUDIT
    }

    public enum ReportFormat {
        PDF, EXCEL, WORD;

        public static boolean valid(String v) {
            return v != null && Arrays.stream(values()).anyMatch(e -> e.name().equalsIgnoreCase(v));
        }
    }

    public enum ExclusionType {
        WHITE, BLACK
    }

    public enum ExclusionScope {
        ISSUE, FINGERPRINT, FILE, RULE
    }

    public enum ExclusionStatus {
        PENDING, ACTIVE, EXPIRED, REVOKED
    }

    public enum AuditAction {
        ISSUE_CREATE, ASSIGN, FIX, REOPEN, CLOSE, FALSE_POSITIVE, WAIVE,
        EXCLUSION_APPLY, EXCLUSION_REVOKE, EXPORT
    }

    public enum ThemeMode {
        LIGHT, DARK, AUTO
    }

    public enum ThemeColor {
        BLUE, CYAN, INDIGO, GREEN, PURPLE, ORANGE
    }

    public enum ChannelType {
        INBOX, EMAIL, WEBHOOK, DINGTALK, WECHAT_WORK, FEISHU
    }
}
