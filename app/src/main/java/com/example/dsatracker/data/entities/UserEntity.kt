package com.example.dsatracker.data.entities

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "users",
    indices = [
        Index(value = ["username"]),
        Index(value = ["created_at"]),
        Index(value = ["supabase_user_id"], unique = true),
    ],
)
data class UserEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "user_id")
    val userId: Long = 0L,
    @ColumnInfo(name = "full_name")
    val fullName: String,
    @ColumnInfo(name = "username")
    val username: String,
    @ColumnInfo(name = "date_of_birth")
    val dateOfBirth: String,
    @ColumnInfo(name = "password_hash")
    val passwordHash: String = "",
    @ColumnInfo(name = "password_salt")
    val passwordSalt: String = "",
    @ColumnInfo(name = "created_at")
    val createdAt: Long,
    @ColumnInfo(name = "supabase_user_id")
    val supabaseUserId: String? = null,
    @ColumnInfo(name = "email")
    val email: String? = null,
)
