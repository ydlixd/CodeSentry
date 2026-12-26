package com.codesentry.service.iam.view;

import com.codesentry.dao.entity.SysProject;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 项目视图：包含负责人展示名，便于列表与详情直接渲染。
 */
@Data
public class ProjectView {

    private Long id;
    private String projectKey;
    private String name;
    private String description;
    private Long orgId;
    private Long ownerId;
    private String ownerName;
    private Long ruleSetId;
    private Long gateConfigId;
    private String languageScope;
    private Integer status;
    private Long baselineRunId;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;

    /**
     * 由实体构建视图。
     */
    public static ProjectView of(SysProject project, String ownerName) {
        ProjectView view = new ProjectView();
        view.setId(project.getId());
        view.setProjectKey(project.getProjectKey());
        view.setName(project.getName());
        view.setDescription(project.getDescription());
        view.setOrgId(project.getOrgId());
        view.setOwnerId(project.getOwnerId());
        view.setOwnerName(ownerName);
        view.setRuleSetId(project.getRuleSetId());
        view.setGateConfigId(project.getGateConfigId());
        view.setLanguageScope(project.getLanguageScope());
        view.setStatus(project.getStatus());
        view.setBaselineRunId(project.getBaselineRunId());
        view.setCreatedAt(project.getCreatedAt());
        view.setUpdatedAt(project.getUpdatedAt());
        return view;
    }
}
