package com.mudlog.data.db

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * 试验记录实体。
 * valuesJson 保存 Map<String,String> 的 Gson JSON（键 = FieldDef.key），
 * CALC 字段不写入（始终实时计算）。
 */
@Entity(tableName = "records")
data class RecordEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    /** 记录名 / 试验名称 */
    val name: String,
    /** 试验日期（epoch millis，本地当天 0 点） */
    val testDate: Long,
    val createdAt: Long,
    val updatedAt: Long,
    /** 各字段值的 JSON，如 {"reading600":"46","reading300":"30"} */
    val valuesJson: String
)