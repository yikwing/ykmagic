package com.yikwing.ykquickdev.db

import androidx.compose.runtime.Immutable
import androidx.room3.ColumnInfo
import androidx.room3.Entity
import androidx.room3.PrimaryKey

@Immutable
@Entity(tableName = "t_chapter")
data class ChapterEntity(
    @ColumnInfo(name = "course_id") val courseId: Int,
    @PrimaryKey val id: Int,
    val name: String,
    val order: Int,
    @ColumnInfo(name = "parent_chapter_id") val parentChapterId: Int,
    @ColumnInfo(name = "user_control_set_top") val userControlSetTop: Boolean,
    val visible: Int,
)
