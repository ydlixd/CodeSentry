package com.codesentry.api.iam.dto;

import com.codesentry.dao.entity.SysUser;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 修改用户请求：仅允许修改基础资料，登录名与口令不在此接口变更。
 */
@Data
public class UserUpdateRequest {

    /** 显示名。 */
    @Size(max = 64, message = "显示名长度不能超过 64")
    private String displayName;

    /** 邮箱。 */
    @Email(message = "邮箱格式不正确")
    @Size(max = 128, message = "邮箱长度不能超过 128")
    private String email;

    /** 手机号。 */
    @Size(max = 32, message = "手机号长度不能超过 32")
    private String phone;

    /** 所属组织。 */
    private Long orgId;

    /** 展示时区。 */
    @Size(max = 64, message = "时区长度不能超过 64")
    private String timezone;

    /** 界面语言。 */
    @Size(max = 16, message = "语言长度不能超过 16")
    private String locale;

    /** 备注。 */
    @Size(max = 256, message = "备注长度不能超过 256")
    private String remark;

    /**
     * 映射为用户实体，仅包含本接口允许变更的字段。
     */
    public SysUser toEntity() {
        SysUser user = new SysUser();
        user.setDisplayName(displayName);
        user.setEmail(email);
        user.setPhone(phone);
        user.setOrgId(orgId);
        user.setTimezone(timezone);
        user.setLocale(locale);
        user.setRemark(remark);
        return user;
    }
}
