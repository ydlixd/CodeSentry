package com.codesentry.service.iam.view;

import com.codesentry.dao.entity.SysUserPref;
import lombok.Data;

/**
 * 界面偏好视图：主题、时区、顶栏时钟与列表页大小。
 */
@Data
public class PreferenceView {

    private Long userId;
    private String themeMode;
    private String themeColor;
    private String timezone;
    private Boolean showClock;
    private Integer pageSize;
    private String language;

    /**
     * 由实体构建视图；show_clock 在库中为 0/1，对外转为布尔值便于前端绑定。
     */
    public static PreferenceView of(SysUserPref pref, Long userId) {
        PreferenceView view = new PreferenceView();
        view.setUserId(userId);
        view.setThemeMode(pref.getThemeMode());
        view.setThemeColor(pref.getThemeColor());
        view.setTimezone(pref.getTimezone());
        view.setShowClock(pref.getShowClock() == null || pref.getShowClock() != 0);
        view.setPageSize(pref.getPageSize());
        view.setLanguage(pref.getLanguage());
        return view;
    }

    /**
     * 无偏好记录时返回系统默认值。
     */
    public static PreferenceView defaults(Long userId) {
        PreferenceView view = new PreferenceView();
        view.setUserId(userId);
        view.setThemeMode("LIGHT");
        view.setThemeColor("BLUE");
        view.setTimezone("Asia/Shanghai");
        view.setShowClock(Boolean.TRUE);
        view.setPageSize(20);
        view.setLanguage("zh_CN");
        return view;
    }
}
