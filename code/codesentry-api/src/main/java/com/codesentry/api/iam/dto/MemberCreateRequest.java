package com.codesentry.api.iam.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 新增项目成员请求。
 */
@Data
public class MemberCreateRequest {

    /** 用户 ID。 */
    @NotNull(message = "用户 ID 不能为空")
    private Long userId;

    /** 项目内角色码。 */
    @NotBlank(message = "项目内角色不能为空")
    @Size(max = 32, message = "角色码长度不能超过 32")
    private String roleCode;

    /** 数据范围 PROJECT/ALL/READONLY。 */
    @Size(max = 16, message = "数据范围长度不能超过 16")
    private String dataScope;
}
