package com.example.dsatracker.data.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.example.dsatracker.data.dao.MasterProblemDao
import com.example.dsatracker.data.dao.SyncDao
import com.example.dsatracker.data.dao.UserDao
import com.example.dsatracker.data.dao.UserProgressDao
import com.example.dsatracker.data.entities.MasterProblemEntity
import com.example.dsatracker.data.entities.SyncQueueEntity
import com.example.dsatracker.data.entities.UserEntity
import com.example.dsatracker.data.entities.UserProgressEntity
import com.example.dsatracker.data.entities.UserSyncStateEntity

@Database(
    entities = [
        UserEntity::class,
        MasterProblemEntity::class,
        UserProgressEntity::class,
        SyncQueueEntity::class,
        UserSyncStateEntity::class,
    ],
    version = DsaTrackerDatabase.DATABASE_VERSION,
    exportSchema = false,
)
abstract class DsaTrackerDatabase : RoomDatabase() {

    abstract fun userDao(): UserDao
    abstract fun masterProblemDao(): MasterProblemDao
    abstract fun userProgressDao(): UserProgressDao
    abstract fun syncDao(): SyncDao

    companion object {
        const val DATABASE_NAME = "dsa_tracker.db"
        const val DATABASE_VERSION = 7

        /**
         * Non-destructive migration adding full_name to users and backfilling existing rows.
         */
        val MIGRATION_1_2: Migration = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE users ADD COLUMN full_name TEXT NOT NULL DEFAULT ''")
                db.execSQL("UPDATE users SET full_name = username WHERE full_name = ''")
            }
        }

        /**
         * Non-destructive migration adding salted password hash columns to users.
         * Legacy rows with empty hash transparently verify against their DOB (DDMMYYYY)
         * and upgrade to a salted PBKDF2 hash on next sign-in or password change.
         */
        val MIGRATION_2_3: Migration = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE users ADD COLUMN password_hash TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE users ADD COLUMN password_salt TEXT NOT NULL DEFAULT ''")
            }
        }

        /**
         * Non-destructive migration updating master_problems to add explicit order_index
         * and allow nullable problem_url (preserving missing URLs as NULL instead of empty strings).
         * Preserves all existing user accounts and progress records.
         */
        val MIGRATION_3_4: Migration = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `master_problems_new` (
                        `problem_id` INTEGER NOT NULL,
                        `order_index` INTEGER NOT NULL,
                        `serial_no` INTEGER NOT NULL,
                        `sub_serial_no` TEXT NOT NULL,
                        `phase` TEXT NOT NULL,
                        `topic` TEXT NOT NULL,
                        `subtopic` TEXT NOT NULL,
                        `problem_name` TEXT NOT NULL,
                        `problem_url` TEXT,
                        `platform` TEXT NOT NULL,
                        `difficulty` TEXT NOT NULL,
                        PRIMARY KEY(`problem_id`)
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    """
                    INSERT INTO `master_problems_new` (
                        `problem_id`, `order_index`, `serial_no`, `sub_serial_no`,
                        `phase`, `topic`, `subtopic`, `problem_name`,
                        `problem_url`, `platform`, `difficulty`
                    )
                    SELECT
                        `problem_id`, `serial_no`, `serial_no`, `sub_serial_no`,
                        `phase`, `topic`, `subtopic`, `problem_name`,
                        NULLIF(`problem_url`, ''), `platform`, `difficulty`
                    FROM `master_problems`
                    """.trimIndent(),
                )
                db.execSQL("DROP TABLE `master_problems`")
                db.execSQL("ALTER TABLE `master_problems_new` RENAME TO `master_problems`")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_master_problems_order_index` ON `master_problems` (`order_index`)")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_master_problems_serial_no_sub_serial_no` ON `master_problems` (`serial_no`, `sub_serial_no`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_master_problems_phase` ON `master_problems` (`phase`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_master_problems_topic` ON `master_problems` (`topic`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_master_problems_platform` ON `master_problems` (`platform`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_master_problems_difficulty` ON `master_problems` (`difficulty`)")
            }
        }

        /**
         * Non-destructive migration upgrading user_progress for Phase 5:
         * - Converts revisit from INTEGER (0/1) to TEXT storing the exact 4 workbook revisit values.
         * - Normalizes any legacy status values (NOT_STARTED/IN_PROGRESS/SOLVED) to exact workbook strings.
         * - Preserves all foreign keys, unique (user_id, problem_id) index, user accounts, master problems,
         *   and existing progress records.
         */
        val MIGRATION_4_5: Migration = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `user_progress_new` (
                        `progress_id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `user_id` INTEGER NOT NULL,
                        `problem_id` INTEGER NOT NULL,
                        `status` TEXT NOT NULL,
                        `notes` TEXT NOT NULL,
                        `revisit` TEXT NOT NULL,
                        `updated_at` INTEGER NOT NULL,
                        FOREIGN KEY(`user_id`) REFERENCES `users`(`user_id`) ON UPDATE NO ACTION ON DELETE CASCADE,
                        FOREIGN KEY(`problem_id`) REFERENCES `master_problems`(`problem_id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    """
                    INSERT INTO `user_progress_new` (
                        `progress_id`, `user_id`, `problem_id`, `status`, `notes`, `revisit`, `updated_at`
                    )
                    SELECT
                        `progress_id`,
                        `user_id`,
                        `problem_id`,
                        CASE `status`
                            WHEN 'SOLVED' THEN 'Done'
                            WHEN 'IN_PROGRESS' THEN 'Tried (couldn''t think of logic)'
                            WHEN 'NOT_STARTED' THEN 'Not Attempted'
                            WHEN 'Not Attempted' THEN 'Not Attempted'
                            WHEN 'Tried (couldn''t think of logic)' THEN 'Tried (couldn''t think of logic)'
                            WHEN 'Logic Done (couldn''t code)' THEN 'Logic Done (couldn''t code)'
                            WHEN 'Code Done (but has error)' THEN 'Code Done (but has error)'
                            WHEN 'Done' THEN 'Done'
                            ELSE 'Not Attempted'
                        END,
                        `notes`,
                        CASE
                            WHEN `revisit` = 1 THEN 'Revisit'
                            WHEN `revisit` = 0 THEN 'Not Attempted'
                            WHEN `revisit` IN ('Not Attempted', 'Revisit', 'Can Revisit', 'No Revisit Required') THEN `revisit`
                            ELSE 'Not Attempted'
                        END,
                        `updated_at`
                    FROM `user_progress`
                    """.trimIndent(),
                )
                db.execSQL("DROP TABLE `user_progress`")
                db.execSQL("ALTER TABLE `user_progress_new` RENAME TO `user_progress`")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_user_progress_user_id_problem_id` ON `user_progress` (`user_id`, `problem_id`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_user_progress_user_id` ON `user_progress` (`user_id`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_user_progress_problem_id` ON `user_progress` (`problem_id`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_user_progress_user_id_status` ON `user_progress` (`user_id`, `status`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_user_progress_user_id_revisit` ON `user_progress` (`user_id`, `revisit`)")
            }
        }

        /**
         * Non-destructive migration upgrading users for Phase 8 Supabase Cloud Foundation:
         * - Adds nullable supabase_user_id (UUID string) with a unique index.
         * - Adds nullable email column for cloud-linked accounts.
         * - Preserves all existing local user accounts, credentials, master problems, and progress rows.
         */
        val MIGRATION_5_6: Migration = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `users` ADD COLUMN `supabase_user_id` TEXT")
                db.execSQL("ALTER TABLE `users` ADD COLUMN `email` TEXT")
                db.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS `index_users_supabase_user_id` ON `users` (`supabase_user_id`)",
                )
            }
        }

        /**
         * Non-destructive migration upgrading the database for Phase 9 offline-first sync:
         * - Creates sync_queue outbox table with UNIQUE(user_id, problem_id) and cascade FKs.
         * - Creates user_sync_state per-user watermark/status table.
         * - Preserves all existing users, 502 master problems, and user_progress records untouched.
         */
        val MIGRATION_6_7: Migration = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `sync_queue` (
                        `queue_id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `user_id` INTEGER NOT NULL,
                        `problem_id` INTEGER NOT NULL,
                        `operation_type` TEXT NOT NULL,
                        `dirty_fields` TEXT NOT NULL,
                        `local_updated_at` INTEGER NOT NULL,
                        `sync_status` TEXT NOT NULL,
                        `retry_count` INTEGER NOT NULL,
                        `next_retry_at` INTEGER NOT NULL,
                        `last_error` TEXT,
                        `created_at` INTEGER NOT NULL,
                        `updated_at` INTEGER NOT NULL,
                        FOREIGN KEY(`user_id`) REFERENCES `users`(`user_id`) ON UPDATE NO ACTION ON DELETE CASCADE,
                        FOREIGN KEY(`problem_id`) REFERENCES `master_problems`(`problem_id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS `index_sync_queue_user_id_problem_id` ON `sync_queue` (`user_id`, `problem_id`)",
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_sync_queue_problem_id` ON `sync_queue` (`problem_id`)",
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_sync_queue_user_id_sync_status` ON `sync_queue` (`user_id`, `sync_status`)",
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_sync_queue_user_id_next_retry_at` ON `sync_queue` (`user_id`, `next_retry_at`)",
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `user_sync_state` (
                        `user_id` INTEGER NOT NULL,
                        `last_pulled_at_iso` TEXT,
                        `last_synced_at_millis` INTEGER,
                        `last_sync_error` TEXT,
                        `auth_expired` INTEGER NOT NULL,
                        PRIMARY KEY(`user_id`),
                        FOREIGN KEY(`user_id`) REFERENCES `users`(`user_id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent(),
                )
            }
        }

        @Volatile
        private var instance: DsaTrackerDatabase? = null

        fun getInstance(context: Context): DsaTrackerDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    DsaTrackerDatabase::class.java,
                    DATABASE_NAME,
                )
                    .addMigrations(
                        MIGRATION_1_2,
                        MIGRATION_2_3,
                        MIGRATION_3_4,
                        MIGRATION_4_5,
                        MIGRATION_5_6,
                        MIGRATION_6_7,
                    )
                    .build()
                    .also { db ->
                        instance = db
                    }
            }
        }
    }
}
