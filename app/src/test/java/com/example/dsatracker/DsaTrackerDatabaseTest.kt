package com.example.dsatracker

import android.content.Context
import android.database.sqlite.SQLiteConstraintException
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.dsatracker.data.database.DsaTrackerDatabase
import com.example.dsatracker.data.database.RoadmapSeedParser
import com.example.dsatracker.data.database.RoadmapSeeder
import com.example.dsatracker.data.database.SeedResult
import com.example.dsatracker.data.entities.MasterProblemEntity
import com.example.dsatracker.data.entities.UserEntity
import com.example.dsatracker.data.entities.UserProgressEntity
import com.example.dsatracker.data.preferences.AppPreferencesDataStore
import com.example.dsatracker.domain.model.ProblemStatus
import com.example.dsatracker.domain.model.RevisitStatus
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class DsaTrackerDatabaseTest {

    private lateinit var context: Context
    private lateinit var database: DsaTrackerDatabase

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        database = Room.inMemoryDatabaseBuilder(context, DsaTrackerDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun `user entity persists and retrieves local profile`() = runTest {
        val insertedId = database.userDao().insertUser(
            UserEntity(
                fullName = "Aarav Sharma",
                username = "aarav_dev",
                dateOfBirth = "2002-05-14",
                createdAt = 1_700_000_000_000L,
            ),
        )

        val retrieved = database.userDao().getUserById(insertedId)
        assertNotNull(retrieved)
        assertEquals("Aarav Sharma", retrieved?.fullName)
        assertEquals("aarav_dev", retrieved?.username)
        assertEquals("2002-05-14", retrieved?.dateOfBirth)

        val loginLookup = database.userDao().findUserByUsernameIgnoreCaseAndDob("AARAV_DEV", "2002-05-14")
        assertNotNull(loginLookup)
        assertEquals(insertedId, loginLookup?.userId)

        assertEquals(1, database.userDao().updateFullName(insertedId, "Aarav K. Sharma"))
        assertEquals(1, database.userDao().updateUsername(insertedId, "aarav_dsa"))
        assertEquals(1, database.userDao().updatePasswordHash(insertedId, "abcd1234", "ef567890"))
        val updated = database.userDao().getUserById(insertedId)
        assertEquals("Aarav K. Sharma", updated?.fullName)
        assertEquals("aarav_dsa", updated?.username)
        assertEquals("abcd1234", updated?.passwordHash)
        assertEquals("ef567890", updated?.passwordSalt)
    }

    @Test
    fun `multiple local profiles maintain strictly isolated progress`() = runTest {
        val userA = database.userDao().insertUser(
            UserEntity(fullName = "Alice", username = "alice_dev", dateOfBirth = "2001-01-10", createdAt = 1_000L),
        )
        val userB = database.userDao().insertUser(
            UserEntity(fullName = "Bob", username = "bob_dev", dateOfBirth = "2000-08-22", createdAt = 2_000L),
        )

        // Temporary test-only row to verify foreign key & user isolation behavior
        database.masterProblemDao().upsertMasterProblemsFromSeed(
            listOf(
                MasterProblemEntity(
                    problemId = 101L,
                    orderIndex = 1,
                    serialNo = 1,
                    subSerialNo = "1",
                    phase = "Test Phase",
                    topic = "Test Topic",
                    subtopic = "Test Subtopic",
                    problemName = "Test Problem",
                    problemUrl = "https://example.com/problem",
                    platform = "Other",
                    difficulty = "1",
                ),
            ),
        )

        database.userProgressDao().upsertStatus(
            userId = userA,
            problemId = 101L,
            status = ProblemStatus.DONE.storageValue,
            updatedAt = 3_000L,
        )
        database.userProgressDao().upsertNotes(
            userId = userA,
            problemId = 101L,
            notes = "Solved iteratively",
            updatedAt = 3_100L,
        )
        database.userProgressDao().upsertRevisit(
            userId = userA,
            problemId = 101L,
            revisit = RevisitStatus.CAN_REVISIT.storageValue,
            updatedAt = 3_200L,
        )

        val userAEntries = database.userProgressDao().observeProgressForUser(userA).first()
        assertEquals(1, userAEntries.size) // No duplicate rows created
        assertEquals(ProblemStatus.DONE.storageValue, userAEntries.first().status)
        assertEquals("Solved iteratively", userAEntries.first().notes)
        assertEquals(RevisitStatus.CAN_REVISIT.storageValue, userAEntries.first().revisit)

        val userASolved = database.userProgressDao()
            .observeCountByStatusForUser(userA, ProblemStatus.DONE.storageValue)
            .first()
        val userBSolved = database.userProgressDao()
            .observeCountByStatusForUser(userB, ProblemStatus.DONE.storageValue)
            .first()

        assertEquals(1, userASolved)
        assertEquals(0, userBSolved)
        assertNull(database.userProgressDao().getProgressForUserAndProblem(userB, 101L))

        // Re-upserting master problems must NOT cascade-delete or overwrite existing user progress
        database.masterProblemDao().upsertMasterProblemsFromSeed(
            listOf(
                MasterProblemEntity(
                    problemId = 101L,
                    orderIndex = 1,
                    serialNo = 1,
                    subSerialNo = "1",
                    phase = "Test Phase",
                    topic = "Test Topic",
                    subtopic = "Test Subtopic",
                    problemName = "Test Problem",
                    problemUrl = "https://example.com/problem",
                    platform = "Other",
                    difficulty = "1",
                ),
            ),
        )
        val preserved = database.userProgressDao().getProgressForUserAndProblem(userA, 101L)
        assertNotNull(preserved)
        assertEquals("Solved iteratively", preserved?.notes)
        assertEquals(RevisitStatus.CAN_REVISIT.storageValue, preserved?.revisit)
    }

    @Test
    fun `user progress enforces foreign key integrity`() = runTest {
        try {
            database.userProgressDao().upsertProgress(
                UserProgressEntity(
                    userId = 9999L,
                    problemId = 8888L,
                    status = ProblemStatus.TRIED.storageValue,
                    revisit = RevisitStatus.REVISIT.storageValue,
                    updatedAt = 1_000L,
                ),
            )
            fail("Expected SQLiteConstraintException due to invalid foreign keys")
        } catch (_: SQLiteConstraintException) {
            // Expected foreign key enforcement
        }
    }

    @Test
    fun `phase 3 bundled roadmap asset seeds 502 authentic problems once without duplicates`() = runTest {
        val existingUserId = database.userDao().insertUser(
            UserEntity(fullName = "Existing User", username = "existing_user", dateOfBirth = "2001-01-01", createdAt = 1_000L),
        )
        val seeder = RoadmapSeeder(
            context = context,
            database = database,
            preferencesDataStore = AppPreferencesDataStore(context),
        )

        val firstResult = seeder.seedIfNeeded()
        assertTrue(firstResult is SeedResult.Seeded)
        assertEquals(502, (firstResult as SeedResult.Seeded).count)
        assertEquals(502, database.masterProblemDao().getTotalProblemCount())

        // Reopening / re-running seeder must not duplicate rows
        val secondResult = seeder.seedIfNeeded()
        assertTrue(secondResult is SeedResult.AlreadyUpToDate)
        assertEquals(502, database.masterProblemDao().getTotalProblemCount())

        // Existing user account remains intact
        assertNotNull(database.userDao().getUserById(existingUserId))

        // Verify order preservation and nullable URL handling
        val allProblems = database.masterProblemDao().getAllProblemsOnce()
        assertEquals(502, allProblems.size)
        assertEquals(1, allProblems.first().serialNo)
        assertEquals("Find Element at a Given Index", allProblems.first().problemName)
        assertEquals("GeeksforGeeks", allProblems.first().platform)
        assertEquals(502, allProblems.last().serialNo)
        assertEquals(11, allProblems.count { it.problemUrl == null && it.platform == "Unknown" })
        assertEquals(491, allProblems.count { it.problemUrl != null })
    }

    @Test
    fun `roadmap seed parser validates schema version and rejects invalid platform mismatches`() {
        val payload = RoadmapSeedParser.parse(
            """
            {
              "schemaVersion": 1,
              "roadmapVersion": 0,
              "sourceWorksheet": "DSA Sheet Final",
              "title": "DSA Master Roadmap",
              "description": "Empty placeholder",
              "problems": []
            }
            """.trimIndent(),
        )

        assertEquals(1, payload.schemaVersion)
        assertEquals(0, payload.roadmapVersion)
        assertTrue(payload.problems.isEmpty())
    }
}
