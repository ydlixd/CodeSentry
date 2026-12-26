package com.codesentry.api.acc.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 仓库连通性测试请求。
 */
@Data
public class RepoTestRequest {

    /** 本地目录或 Git 地址。 */
    @NotBlank(message = "仓库地址不能为空")
    @Size(max = 512, message = "仓库地址长度不能超过 512")
    private String repoUrl;

    /** 凭证类型 NONE/PASSWORD/SSH_KEY/TOKEN。 */
    @Size(max = 16, message = "凭证类型长度不能超过 16")
    private String credentialType;

    /** 凭证明文，公开仓库可为空。 */
    @Size(max = 4096, message = "凭证长度不能超过 4096")
    private String credential;
}
