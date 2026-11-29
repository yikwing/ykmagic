package com.yikwing.ykquickdev.db

import androidx.room3.Database
import androidx.room3.RoomDatabase

@Database(
    entities = [User::class, ChapterEntity::class],
    version = 1,
    exportSchema = true,
    autoMigrations = [],
)
abstract class UserDatabase : RoomDatabase() {
    abstract fun getUserDao(): UserDao

    abstract fun getChapterDao(): ChapterDao
}
