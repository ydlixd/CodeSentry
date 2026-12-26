package com.codesentry.api.iss.dto;

import lombok.Data;

/**
 * 关闭问题请求。
 */
@Data
public class CloseRequest {

    /** 关闭备注。 */
    private String remark;
}
