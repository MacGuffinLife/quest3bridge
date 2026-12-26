package com.example.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface AppProfileDao {
    @Query("SELECT * FROM app_compat_profiles ORDER BY isFavorite DESC, lastLaunchedAt DESC, displayName ASC")
    fun observeAllProfiles(): Flow<List<AppCompatProfile>>

    @Query("SELECT * FROM app_compat_profiles WHERE packageName = :packageName LIMIT 1")
    suspend fun getProfile(packageName: String): AppCompatProfile?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertProfile(profile: AppCompatProfile)

    @Query("DELETE FROM app_compat_profiles WHERE packageName = :packageName")
    suspend fun deleteProfile(packageName: String)

    @Query("UPDATE app_compat_profiles SET lastLaunchedAt = :timestamp WHERE packageName = :packageName")
    suspend fun markLaunched(packageName: String, timestamp: Long)
}
