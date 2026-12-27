package com.example.data

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "tasks")
data class TaskEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val title: String,
    val description: String = "",
    val category: String = "General",
    val priority: String = "Medium", // Low, Medium, High
    val isCompleted: Boolean = false,
    val dueDate: Long = System.currentTimeMillis() + 86400000L,
    val createdAt: Long = System.currentTimeMillis()
)
