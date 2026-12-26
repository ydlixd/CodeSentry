package com.codesentry.service.iam.view;

import com.codesentry.dao.entity.SysUser;
import com.codesentry.service.iam.support.Masks;
import lombok.Data;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * 用户视图：对外返回的用户信息，密码哈希永不出参，邮箱与手机号做掩码处理。
 */
@Data
public class UserView {

    private Long id;
    private String username;
    private String displayName;
    private String email;
    private String phone;
    private Long orgId;
    private String source;
    private Integer status;
    private Integer failCount;
    private LocalDateTime lockedUntil;
    private LocalDateTime lastLoginAt;
    private String timezone;
    private String locale;
    private String remark;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    private List<String> roles = new ArrayList<>();

    /**
     * 由实体构建视图，邮箱与手机号脱敏。
     */
    public static UserView of(SysUser user, List<String> roles) {
        UserView view = new UserView();
        view.setId(user.getId());
        view.setUsername(user.getUsername());
        view.setDisplayName(user.getDisplayName());
        view.setEmail(Masks.email(user.getEmail()));
        view.setPhone(Masks.phone(user.getPhone()));
        view.setOrgId(user.getOrgId());
        view.setSource(user.getSource());
        view.setStatus(user.getStatus());
        view.setFailCount(user.getFailCount());
        view.setLockedUntil(user.getLockedUntil());
        view.setLastLoginAt(user.getLastLoginAt());
        view.setTimezone(user.getTimezone());
        view.setLocale(user.getLocale());
        view.setRemark(user.getRemark());
        view.setCreatedAt(user.getCreatedAt());
        view.setUpdatedAt(user.getUpdatedAt());
        view.setRoles(roles == null ? new ArrayList<>() : new ArrayList<>(roles));
        return view;
    }
}
