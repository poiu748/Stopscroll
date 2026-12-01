package com.stopscroll.app.data.remote;

public final class ChildAppUsageDto {
    private String packageName;
    private String appName;
    private long usageMillis;

    public String getPackageName() {
        return packageName;
    }

    public String getAppName() {
        return appName;
    }

    public long getUsageMillis() {
        return usageMillis;
    }
}
