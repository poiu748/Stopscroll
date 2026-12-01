package com.stopscroll.app.data.local;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.room.Entity;

@Entity(
        tableName = "app_limit_cache",
        primaryKeys = {"accountId", "packageName"}
)
public class AppLimitCacheEntity {
    public final long accountId;

    @NonNull
    public final String packageName;

    @NonNull
    public final String appName;

    public final int limitMinutes;
    public final boolean limited;
    public final long updatedAt;
    @Nullable
    public final String blockedDate;

    public AppLimitCacheEntity(
            long accountId,
            @NonNull String packageName,
            @NonNull String appName,
            int limitMinutes,
            boolean limited,
            long updatedAt,
            @Nullable String blockedDate
    ) {
        this.accountId = accountId;
        this.packageName = packageName;
        this.appName = appName;
        this.limitMinutes = limitMinutes;
        this.limited = limited;
        this.updatedAt = updatedAt;
        this.blockedDate = blockedDate;
    }
}
