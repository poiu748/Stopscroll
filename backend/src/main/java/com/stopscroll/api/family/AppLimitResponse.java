package com.stopscroll.api.family;

public record AppLimitResponse(
        String packageName,
        String appName,
        int limitMinutes,
        boolean limited
) {
}
