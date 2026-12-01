package com.stopscroll.app.data.local;

import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;

import java.util.List;

@Dao
public interface AppLimitCacheDao {
    @Query("SELECT * FROM app_limit_cache WHERE accountId = :accountId ORDER BY appName COLLATE NOCASE")
    List<AppLimitCacheEntity> getForAccount(long accountId);

    @Query("UPDATE app_limit_cache SET accountId = :accountId WHERE accountId = 0")
    void migrateLegacyLimits(long accountId);

    @Query("UPDATE app_limit_cache SET blockedDate = :blockedDate WHERE accountId = :accountId AND packageName = :packageName")
    void setBlockedDate(long accountId, String packageName, String blockedDate);

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    void upsert(AppLimitCacheEntity appLimit);

    @Query("DELETE FROM app_limit_cache WHERE accountId = :accountId AND packageName = :packageName")
    void delete(long accountId, String packageName);
}
