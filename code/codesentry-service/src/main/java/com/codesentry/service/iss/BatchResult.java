package com.codesentry.service.iss;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/**
 * 批量操作结果：逐条执行并汇总成功、失败明细，单条非法流转不阻断整批。
 */
@Data
public class BatchResult {

    /** 成功条数。 */
    private int successCount;

    /** 失败条数。 */
    private int failedCount;

    /** 失败明细。 */
    private List<Failure> failures = new ArrayList<>();

    /** 记录一条成功。 */
    public void success() {
        successCount++;
    }

    /** 记录一条失败。 */
    public void fail(Long issueId, String code, String message) {
        failedCount++;
        failures.add(new Failure(issueId, code, message));
    }

    /** 单条失败明细。 */
    @Data
    public static class Failure {

        /** 问题 ID。 */
        private Long issueId;

        /** 错误码。 */
        private String code;

        /** 错误说明。 */
        private String message;

        public Failure() {
        }

        public Failure(Long issueId, String code, String message) {
            this.issueId = issueId;
            this.code = code;
            this.message = message;
        }
    }
}
