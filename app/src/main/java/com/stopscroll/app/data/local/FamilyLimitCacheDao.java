package com.stopscroll.app.data.local;

import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;

import java.util.List;

@Dao
public interface FamilyLimitCacheDao {
    @Query("SELECT * FROM family_limit_cache WHERE childId = :childId ORDER BY appName COLLATE NOCASE")
    List<FamilyLimitCacheEntity> getForChild(long childId);

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    void upsertAll(List<FamilyLimitCacheEntity> limits);

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    void upsert(FamilyLimitCacheEntity limit);

    @Query("DELETE FROM family_limit_cache WHERE childId = :childId AND packageName = :packageName")
    void delete(long childId, String packageName);

    @Query("UPDATE family_limit_cache SET blockedDate = :blockedDate WHERE childId = :childId AND packageName = :packageName")
    void setBlockedDate(long childId, String packageName, String blockedDate);

    @Query("DELETE FROM family_limit_cache WHERE childId = :childId")
    void deleteForChild(long childId);
}
