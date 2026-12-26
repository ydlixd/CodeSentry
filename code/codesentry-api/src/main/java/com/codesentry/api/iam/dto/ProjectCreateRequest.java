package com.codesentry.api.iam.dto;

import com.codesentry.dao.entity.SysProject;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 新建项目请求。
 */
@Data
public class ProjectCreateRequest {

    /** 项目标识，小写字母数字中划线。 */
    @NotBlank(message = "项目标识不能为空")
    @Pattern(regexp = "^[a-z0-9][a-z0-9-]{1,31}$", message = "项目标识需为 2-32 位小写字母、数字或中划线")
    private String projectKey;

    /** 项目名称。 */
    @NotBlank(message = "项目名称不能为空")
    @Size(max = 64, message = "项目名称长度不能超过 64")
    private String name;

    /** 项目描述。 */
    @Size(max = 512, message = "项目描述长度不能超过 512")
    private String description;

    /** 所属组织，为空时挂到默认组织。 */
    private Long orgId;

    /** 项目负责人，为空时取当前登录用户。 */
    private Long ownerId;

    /** 绑定的规则集。 */
    private Long ruleSetId;

    /** 绑定的门禁配置。 */
    private Long gateConfigId;

    /** 语言范围，逗号分隔。 */
    @Size(max = 128, message = "语言范围长度不能超过 128")
    private String languageScope;

    /** 项目状态 1 启用 0 归档。 */
    private Integer status;

    /**
     * 映射为项目实体。
     */
    public SysProject toEntity() {
        SysProject project = new SysProject();
        project.setProjectKey(projectKey);
        project.setName(name);
        project.setDescription(description);
        project.setOrgId(orgId);
        project.setOwnerId(ownerId);
        project.setRuleSetId(ruleSetId);
        project.setGateConfigId(gateConfigId);
        project.setLanguageScope(languageScope);
        project.setStatus(status);
        return project;
    }
}
