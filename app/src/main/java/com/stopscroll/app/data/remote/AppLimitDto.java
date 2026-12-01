package com.stopscroll.app.data.remote;

public final class AppLimitDto {
    private String packageName;
    private String appName;
    private int limitMinutes;
    private boolean limited;

    public AppLimitDto() {
    }

    public AppLimitDto(String packageName, String appName, int limitMinutes, boolean limited) {
        this.packageName = packageName;
        this.appName = appName;
        this.limitMinutes = limitMinutes;
        this.limited = limited;
    }

    public String getPackageName() {
        return packageName;
    }

    public String getAppName() {
        return appName;
    }

    public int getLimitMinutes() {
        return limitMinutes;
    }

    public boolean isLimited() {
        return limited;
    }

    public void setPackageName(String packageName) {
        this.packageName = packageName;
    }

    public void setAppName(String appName) {
        this.appName = appName;
    }

    public void setLimitMinutes(int limitMinutes) {
        this.limitMinutes = limitMinutes;
    }

    public void setLimited(boolean limited) {
        this.limited = limited;
    }
}
