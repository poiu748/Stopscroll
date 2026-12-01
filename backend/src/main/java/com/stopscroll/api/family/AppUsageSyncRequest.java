package com.stopscroll.api.family;

import java.util.List;

public record AppUsageSyncRequest(String date, List<Entry> apps) {
    public record Entry(String packageName, String appName, Long usageMillis) {
    }
}
