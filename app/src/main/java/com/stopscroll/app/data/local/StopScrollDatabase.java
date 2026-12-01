package com.stopscroll.app.data.local;

import android.content.Context;

import androidx.room.Database;
import androidx.room.RoomDatabase;
import androidx.room.Room;
import androidx.room.migration.Migration;
import androidx.sqlite.db.SupportSQLiteDatabase;

@Database(
        entities = {AppLimitCacheEntity.class, FamilyLimitCacheEntity.class},
        version = 4,
        exportSchema = false
)
public abstract class StopScrollDatabase extends RoomDatabase {
    private static final Migration MIGRATION_1_2 = new Migration(1, 2) {
        @Override
        public void migrate(SupportSQLiteDatabase database) {
            database.execSQL(
                    "CREATE TABLE IF NOT EXISTS family_limit_cache (" +
                            "childId INTEGER NOT NULL, " +
                            "packageName TEXT NOT NULL, " +
                            "appName TEXT NOT NULL, " +
                            "limitMinutes INTEGER NOT NULL, " +
                            "limited INTEGER NOT NULL, " +
                            "updatedAt INTEGER NOT NULL, " +
                            "PRIMARY KEY(childId, packageName))"
            );
        }
    };

    private static final Migration MIGRATION_3_4 = new Migration(3, 4) {
        @Override
        public void migrate(SupportSQLiteDatabase database) {
            database.execSQL("ALTER TABLE app_limit_cache ADD COLUMN blockedDate TEXT");
            database.execSQL("ALTER TABLE family_limit_cache ADD COLUMN blockedDate TEXT");
        }
    };

    private static final Migration MIGRATION_2_3 = new Migration(2, 3) {
        @Override
        public void migrate(SupportSQLiteDatabase database) {
            database.execSQL(
                    "CREATE TABLE app_limit_cache_new (" +
                            "accountId INTEGER NOT NULL, " +
                            "packageName TEXT NOT NULL, " +
                            "appName TEXT NOT NULL, " +
                            "limitMinutes INTEGER NOT NULL, " +
                            "limited INTEGER NOT NULL, " +
                            "updatedAt INTEGER NOT NULL, " +
                            "PRIMARY KEY(accountId, packageName))"
            );
            database.execSQL(
                    "INSERT INTO app_limit_cache_new " +
                            "(accountId, packageName, appName, limitMinutes, limited, updatedAt) " +
                            "SELECT 0, packageName, appName, limitMinutes, limited, updatedAt " +
                            "FROM app_limit_cache"
            );
            database.execSQL("DROP TABLE app_limit_cache");
            database.execSQL("ALTER TABLE app_limit_cache_new RENAME TO app_limit_cache");
        }
    };

    private static volatile StopScrollDatabase instance;

    public abstract AppLimitCacheDao appLimitCacheDao();

    public abstract FamilyLimitCacheDao familyLimitCacheDao();

    public static StopScrollDatabase getInstance(Context context) {
        if (instance == null) {
            synchronized (StopScrollDatabase.class) {
                if (instance == null) {
                    // La base Room reste locale et les accès disque doivent rester hors UI.
                    instance = Room.databaseBuilder(
                                    context.getApplicationContext(),
                                    StopScrollDatabase.class,
                                    "stopscroll.db"
                            )
                            .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)
                            .build();
                }
            }
        }
        return instance;
    }
}
