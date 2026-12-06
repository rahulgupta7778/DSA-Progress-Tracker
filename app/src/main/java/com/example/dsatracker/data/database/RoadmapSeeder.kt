package com.example.dsatracker.data.database

import android.content.Context
import androidx.room.withTransaction
import com.example.dsatracker.data.preferences.AppPreferencesDataStore
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

sealed interface SeedResult {
    data object EmptyAssetPlaceholder : SeedResult
    data class AlreadyUpToDate(val version: Int) : SeedResult
    data class Seeded(val version: Int, val count: Int) : SeedResult
    data class Error(val message: String, val cause: Throwable? = null) : SeedResult
}

/**
 * Asset-based versioned seeder for the bundled authentic master DSA roadmap.
 * Runs exclusively off the main thread, validates every record before insertion,
 * upserts transactionally without overwriting user progress, and marks the version
 * complete only after the Room transaction succeeds.
 */
class RoadmapSeeder(
    private val context: Context,
    private val database: DsaTrackerDatabase,
    private val preferencesDataStore: AppPreferencesDataStore,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val assetPath: String = DEFAULT_ASSET_PATH,
) {

    private val seedMutex = Mutex()

    suspend fun seedIfNeeded(): SeedResult = withContext(ioDispatcher) {
        seedMutex.withLock {
            try {
                val rawJson = context.assets.open(assetPath).bufferedReader().use { it.readText() }
                val payload = RoadmapSeedParser.parse(rawJson)

                if (payload.problems.isEmpty() || payload.roadmapVersion <= 0) {
                    return@withLock SeedResult.EmptyAssetPlaceholder
                }

                val currentSeededVersion = preferencesDataStore.seededRoadmapVersion.first()
                val existingCount = database.masterProblemDao().getTotalProblemCount()

                if (currentSeededVersion >= payload.roadmapVersion && existingCount >= payload.problems.size) {
                    return@withLock SeedResult.AlreadyUpToDate(currentSeededVersion)
                }

                val seededCount = database.withTransaction {
                    database.masterProblemDao().upsertMasterProblemsFromSeed(payload.problems)
                    database.masterProblemDao().getTotalProblemCount()
                }
                check(seededCount >= payload.problems.size) {
                    "Expected at least ${payload.problems.size} master problems after seeding, found $seededCount"
                }

                // Mark seeding complete only after the Room transaction has committed cleanly
                preferencesDataStore.setSeededRoadmapVersion(payload.roadmapVersion)

                SeedResult.Seeded(
                    version = payload.roadmapVersion,
                    count = payload.problems.size,
                )
            } catch (exception: Exception) {
                SeedResult.Error(
                    message = exception.message ?: "Failed to seed master DSA roadmap.",
                    cause = exception,
                )
            }
        }
    }

    companion object {
        const val DEFAULT_ASSET_PATH = "dsa_roadmap.json"
    }
}
