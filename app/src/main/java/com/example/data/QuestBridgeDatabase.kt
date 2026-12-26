package com.example.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [AppCompatProfile::class],
    version = 1,
    exportSchema = false,
)
abstract class QuestBridgeDatabase : RoomDatabase() {
    abstract fun appProfileDao(): AppProfileDao

    companion object {
        @Volatile
        private var instance: QuestBridgeDatabase? = null

        fun getInstance(context: Context): QuestBridgeDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    QuestBridgeDatabase::class.java,
                    "questbridge_profiles.db",
                ).build().also { instance = it }
            }
        }
    }
}
