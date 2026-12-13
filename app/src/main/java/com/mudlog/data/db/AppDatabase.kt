package com.mudlog.data.db

import androidx.room.Database
import androidx.room.RoomDatabase

/** Room 数据库：只有一张 records 表 */
@Database(
    entities = [RecordEntity::class],
    version = 1,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun recordDao(): RecordDao
}