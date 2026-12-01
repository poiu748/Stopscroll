package com.stopscroll.api.family;

public record AppLimitRequest(String packageName, String appName, Integer limitMinutes, Boolean limited) {
}
