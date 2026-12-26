package com.example.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [AppCompatProfile::class],
    version = 2,
    exportSchema = false,
)
abstract class QuestBridgeDatabase : RoomDatabase() {
    abstract fun appProfileDao(): AppProfileDao

    companion object {
        @Volatile
        private var instance: QuestBridgeDatabase? = null

        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE app_compat_profiles ADD COLUMN preLaunchCleanModeName TEXT NOT NULL DEFAULT 'FORCE_STOP_COLD'",
                )
            }
        }

        fun getInstance(context: Context): QuestBridgeDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    QuestBridgeDatabase::class.java,
                    "questbridge_profiles.db",
                )
                    .addMigrations(MIGRATION_1_2)
                    .fallbackToDestructiveMigration(dropAllTables = true)
                    .build()
                    .also { instance = it }
            }
        }
    }
}
