package com.codesentry.api.iam.dto;

import com.codesentry.dao.entity.SysUserPref;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 界面偏好修改请求：主题模式/主题色/时区/顶栏时钟/列表页大小。
 */
@Data
public class PreferenceUpdateRequest {

    /** 主题模式 LIGHT/DARK/AUTO。 */
    @Size(max = 8, message = "主题模式长度不能超过 8")
    private String themeMode;

    /** 主题色 BLUE/CYAN/INDIGO/GREEN/PURPLE/ORANGE。 */
    @Size(max = 16, message = "主题色长度不能超过 16")
    private String themeColor;

    /** IANA 时区。 */
    @Size(max = 64, message = "时区长度不能超过 64")
    private String timezone;

    /** 是否显示顶栏时钟。 */
    private Boolean showClock;

    /** 列表默认页大小，取值 10/20/50/100。 */
    private Integer pageSize;

    /** 界面语言。 */
    @Size(max = 8, message = "语言长度不能超过 8")
    private String language;

    /**
     * 映射为偏好实体，布尔时钟转为数据库 0/1。
     */
    public SysUserPref toEntity() {
        SysUserPref pref = new SysUserPref();
        pref.setThemeMode(themeMode);
        pref.setThemeColor(themeColor);
        pref.setTimezone(timezone);
        pref.setShowClock(showClock == null ? null : (showClock ? 1 : 0));
        pref.setPageSize(pageSize);
        pref.setLanguage(language);
        return pref;
    }
}
