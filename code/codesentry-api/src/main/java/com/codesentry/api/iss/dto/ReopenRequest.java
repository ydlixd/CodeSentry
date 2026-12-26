package com.codesentry.api.iss.dto;

import lombok.Data;

/**
 * 重开问题请求。
 */
@Data
public class ReopenRequest {

    /** 重开备注。 */
    private String remark;
}
