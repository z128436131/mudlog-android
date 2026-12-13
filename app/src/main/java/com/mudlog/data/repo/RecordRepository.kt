package com.mudlog.data.repo

import com.mudlog.data.db.Converters
import com.mudlog.data.db.RecordDao
import com.mudlog.data.db.RecordEntity
import kotlinx.coroutines.flow.Flow

/** 一条待导入记录（CSV 解析结果） */
data class ImportRow(
    val name: String,
    val testDate: Long,
    val values: Map<String, String>
)

/** 记录仓库：对 DAO 的封装 + JSON 值解析 */
class RecordRepository(private val dao: RecordDao) {

    val records: Flow<List<RecordEntity>> = dao.observeAll()

    /** 解析一条记录的字段值 */
    fun valuesOf(entity: RecordEntity): Map<String, String> = Converters.jsonToMap(entity.valuesJson)

    suspend fun get(id: Long): RecordEntity? = dao.getById(id)

    /** 一次性全量（导出 / 打印用） */
    suspend fun all(): List<RecordEntity> = dao.getAll()

    /**
     * 新增或更新。
     * @param id null 或 <=0 表示新增
     * @return 实际写入的行 id
     */
    suspend fun save(
        id: Long?,
        name: String,
        testDate: Long,
        values: Map<String, String>
    ): Long {
        val now = System.currentTimeMillis()
        val clean = values.filterValues { it.isNotBlank() }
        val json = Converters.mapToJson(clean)

        return if (id == null || id <= 0L) {
            dao.upsert(
                RecordEntity(
                    name = name,
                    testDate = testDate,
                    createdAt = now,
                    updatedAt = now,
                    valuesJson = json
                )
            )
        } else {
            val old = dao.getById(id)
            dao.upsert(
                RecordEntity(
                    id = id,
                    name = name,
                    testDate = testDate,
                    createdAt = old?.createdAt ?: now,
                    updatedAt = now,
                    valuesJson = json
                )
            )
        }
    }

    suspend fun delete(id: Long) {
        dao.delete(id)
    }

    /** 批量导入 */
    suspend fun importRecords(rows: List<ImportRow>) {
        val now = System.currentTimeMillis()
        rows.forEach { row ->
            dao.upsert(
                RecordEntity(
                    name = row.name,
                    testDate = row.testDate,
                    createdAt = now,
                    updatedAt = now,
                    valuesJson = Converters.mapToJson(row.values.filterValues { it.isNotBlank() })
                )
            )
        }
    }
}