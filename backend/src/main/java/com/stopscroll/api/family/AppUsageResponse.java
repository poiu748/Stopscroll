package com.stopscroll.api.family;

public record AppUsageResponse(String packageName, String appName, long usageMillis) {
}
