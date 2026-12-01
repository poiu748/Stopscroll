package com.stopscroll.app.data.remote;

import java.util.List;

public final class AppUsageSyncRequest {
    public final String date;
    public final List<Entry> apps;

    public AppUsageSyncRequest(String date, List<Entry> apps) {
        this.date = date;
        this.apps = apps;
    }

    public static final class Entry {
        public final String packageName;
        public final String appName;
        public final long usageMillis;

        public Entry(String packageName, String appName, long usageMillis) {
            this.packageName = packageName;
            this.appName = appName;
            this.usageMillis = usageMillis;
        }
    }
}
