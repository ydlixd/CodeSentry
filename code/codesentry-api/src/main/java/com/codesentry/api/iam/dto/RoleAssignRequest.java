package com.codesentry.api.iam.dto;

import jakarta.validation.constraints.NotEmpty;
import lombok.Data;

import java.util.List;

/**
 * 用户角色分配请求：整体替换用户角色。
 */
@Data
public class RoleAssignRequest {

    /** 角色码集合，至少一个。 */
    @NotEmpty(message = "角色不能为空")
    private List<String> roles;
}
