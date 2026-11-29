package com.yikwing.ykquickdev.api.entity

import com.yikwing.ykquickdev.db.ChapterEntity
import kotlinx.serialization.Serializable

@Serializable
data class ChapterBean(
    val courseId: Int,
    val id: Int,
    val name: String,
    val order: Int,
    val parentChapterId: Int,
    val userControlSetTop: Boolean,
    val visible: Int,
)

fun ChapterBean.toEntity(): ChapterEntity =
    ChapterEntity(
        courseId = courseId,
        id = id,
        name = name,
        order = order,
        parentChapterId = parentChapterId,
        userControlSetTop = userControlSetTop,
        visible = visible,
    )
