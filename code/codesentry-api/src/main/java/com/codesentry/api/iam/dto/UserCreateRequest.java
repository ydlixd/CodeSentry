package com.codesentry.api.iam.dto;

import com.codesentry.dao.entity.SysUser;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.List;

/**
 * 新建用户请求：口令单独传递，由服务层做 BCrypt 哈希，DTO 不接触哈希逻辑。
 */
@Data
public class UserCreateRequest {

    /** 登录名。 */
    @NotBlank(message = "登录名不能为空")
    @Size(max = 64, message = "登录名长度不能超过 64")
    private String username;

    /** 明文口令，至少 8 位且包含字母与数字。 */
    @NotBlank(message = "口令不能为空")
    @Size(min = 8, max = 64, message = "口令长度需为 8-64 位")
    private String password;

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

    /** 角色码集合。 */
    private List<String> roleCodes;

    /**
     * 映射为用户实体（不含口令哈希）。
     */
    public SysUser toEntity() {
        SysUser user = new SysUser();
        user.setUsername(username);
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
