package com.example.data

import kotlinx.coroutines.flow.Flow

class AppProfileRepository(
    private val dao: AppProfileDao,
) {
    val savedProfiles: Flow<List<AppCompatProfile>> = dao.observeAllProfiles()

    suspend fun getOrCreateProfile(packageName: String, displayName: String): AppCompatProfile {
        return dao.getProfile(packageName) ?: BuiltInCompatRules.defaultProfileFor(packageName, displayName)
    }

    suspend fun saveProfile(profile: AppCompatProfile) {
        dao.upsertProfile(profile)
    }

    suspend fun resetToDefault(packageName: String, displayName: String): AppCompatProfile {
        dao.deleteProfile(packageName)
        return BuiltInCompatRules.defaultProfileFor(packageName, displayName)
    }

    suspend fun toggleFavorite(packageName: String, displayName: String) {
        val current = getOrCreateProfile(packageName, displayName)
        dao.upsertProfile(current.copy(isFavorite = !current.isFavorite))
    }

    suspend fun recordLaunch(profile: AppCompatProfile) {
        val now = System.currentTimeMillis()
        dao.upsertProfile(profile.copy(lastLaunchedAt = now))
    }
}
