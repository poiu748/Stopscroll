package com.stopscroll.app.data.remote;

public final class AppLimitRequest {
    public final String packageName;
    public final String appName;
    public final int limitMinutes;
    public final boolean limited;

    public AppLimitRequest(String packageName, String appName, int limitMinutes, boolean limited) {
        this.packageName = packageName;
        this.appName = appName;
        this.limitMinutes = limitMinutes;
        this.limited = limited;
    }
}
