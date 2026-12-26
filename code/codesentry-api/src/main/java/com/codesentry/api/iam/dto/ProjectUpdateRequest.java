package com.codesentry.api.iam.dto;

import com.codesentry.dao.entity.SysProject;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 修改项目请求：项目标识创建后不可变更。
 */
@Data
public class ProjectUpdateRequest {

    /** 项目名称。 */
    @Size(max = 64, message = "项目名称长度不能超过 64")
    private String name;

    /** 项目描述。 */
    @Size(max = 512, message = "项目描述长度不能超过 512")
    private String description;

    /** 所属组织。 */
    private Long orgId;

    /** 项目负责人。 */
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
     * 映射为项目实体，仅包含本接口允许变更的字段。
     */
    public SysProject toEntity() {
        SysProject project = new SysProject();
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
