package com.codesentry.api.iss.dto;

import lombok.Data;

/**
 * 标记修复请求：备注与修复提交号。
 */
@Data
public class FixRequest {

    /** 修复备注。 */
    private String remark;

    /** 修复提交号。 */
    private String commitId;
}
