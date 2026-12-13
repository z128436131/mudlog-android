package com.mudlog.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

/** 记录表访问接口 */
@Dao
interface RecordDao {

    /** 列表页用：按试验日期倒序（同日按 id 倒序） */
    @Query("SELECT * FROM records ORDER BY testDate DESC, id DESC")
    fun observeAll(): Flow<List<RecordEntity>>

    /** 一次性全量（导出 / 打印用） */
    @Query("SELECT * FROM records ORDER BY testDate DESC, id DESC")
    suspend fun getAll(): List<RecordEntity>

    @Query("SELECT * FROM records WHERE id = :id")
    suspend fun getById(id: Long): RecordEntity?

    /** id=0 时插入新行，非 0 时覆盖同一行 */
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(e: RecordEntity): Long

    @Query("DELETE FROM records WHERE id = :id")
    suspend fun delete(id: Long)
}