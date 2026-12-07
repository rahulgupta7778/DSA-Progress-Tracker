package com.example.dsatracker.data.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.example.dsatracker.data.entities.UserEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface UserDao {

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertUser(user: UserEntity): Long

    @Query("SELECT * FROM users WHERE user_id = :userId LIMIT 1")
    fun observeUserById(userId: Long): Flow<UserEntity?>

    @Query("SELECT * FROM users WHERE user_id = :userId LIMIT 1")
    suspend fun getUserById(userId: Long): UserEntity?

    @Query("SELECT * FROM users ORDER BY created_at DESC LIMIT 1")
    suspend fun getLatestUser(): UserEntity?

    @Query("SELECT * FROM users WHERE LOWER(username) = LOWER(:username) LIMIT 1")
    suspend fun findUserByUsernameIgnoreCase(username: String): UserEntity?

    @Query(
        "SELECT * FROM users WHERE LOWER(username) = LOWER(:username) AND date_of_birth = :dateOfBirth LIMIT 1",
    )
    suspend fun findUserByUsernameIgnoreCaseAndDob(
        username: String,
        dateOfBirth: String,
    ): UserEntity?

    @Query("UPDATE users SET full_name = :fullName WHERE user_id = :userId")
    suspend fun updateFullName(userId: Long, fullName: String): Int

    @Query("UPDATE users SET username = :username WHERE user_id = :userId")
    suspend fun updateUsername(userId: Long, username: String): Int

    @Query("UPDATE users SET password_hash = :passwordHash, password_salt = :passwordSalt WHERE user_id = :userId")
    suspend fun updatePasswordHash(userId: Long, passwordHash: String, passwordSalt: String): Int

    @Query("SELECT * FROM users WHERE supabase_user_id = :supabaseUserId LIMIT 1")
    suspend fun findUserBySupabaseUserId(supabaseUserId: String): UserEntity?

    @Query("SELECT * FROM users WHERE LOWER(email) = LOWER(:email) LIMIT 1")
    suspend fun findUserByEmailIgnoreCase(email: String): UserEntity?

    /**
     * Guards against linking one local account to multiple cloud accounts by requiring
     * supabase_user_id IS NULL. Also clears any legacy local password hash/salt once cloud-linked.
     */
    @Query(
        "UPDATE users SET supabase_user_id = :supabaseUserId, email = :email, password_hash = '', password_salt = '' " +
            "WHERE user_id = :userId AND supabase_user_id IS NULL",
    )
    suspend fun linkUserToSupabase(
        userId: Long,
        supabaseUserId: String,
        email: String,
    ): Int

    @Query(
        "UPDATE users SET full_name = :fullName, username = :username, date_of_birth = :dateOfBirth, email = :email " +
            "WHERE user_id = :userId",
    )
    suspend fun updateCloudProfileFields(
        userId: Long,
        fullName: String,
        username: String,
        dateOfBirth: String,
        email: String?,
    ): Int

    @Query("SELECT * FROM users ORDER BY created_at ASC")
    fun observeAllUsers(): Flow<List<UserEntity>>

    @Query("SELECT COUNT(*) FROM users")
    suspend fun getUserCount(): Int

    @Query("SELECT COUNT(*) FROM users WHERE supabase_user_id IS NULL OR supabase_user_id = ''")
    suspend fun getUnlinkedLocalUserCount(): Int

    @Query("DELETE FROM users WHERE user_id = :userId")
    suspend fun deleteUserById(userId: Long): Int
}
