package com.example.dsatracker.data.entities

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Shared read-only reference table for the bundled master DSA roadmap.
 * Populated exclusively via versioned asset seeding from the authentic workbook data.
 */
@Entity(
    tableName = "master_problems",
    indices = [
        Index(value = ["order_index"]),
        Index(value = ["serial_no", "sub_serial_no"], unique = true),
        Index(value = ["phase"]),
        Index(value = ["topic"]),
        Index(value = ["platform"]),
        Index(value = ["difficulty"]),
    ],
)
data class MasterProblemEntity(
    @PrimaryKey
    @ColumnInfo(name = "problem_id")
    val problemId: Long,
    @ColumnInfo(name = "order_index")
    val orderIndex: Int,
    @ColumnInfo(name = "serial_no")
    val serialNo: Int,
    @ColumnInfo(name = "sub_serial_no")
    val subSerialNo: String,
    @ColumnInfo(name = "phase")
    val phase: String,
    @ColumnInfo(name = "topic")
    val topic: String,
    @ColumnInfo(name = "subtopic")
    val subtopic: String,
    @ColumnInfo(name = "problem_name")
    val problemName: String,
    @ColumnInfo(name = "problem_url")
    val problemUrl: String?,
    @ColumnInfo(name = "platform")
    val platform: String,
    @ColumnInfo(name = "difficulty")
    val difficulty: String,
)
