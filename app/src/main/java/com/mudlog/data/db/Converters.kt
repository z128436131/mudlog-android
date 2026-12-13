package com.mudlog.data.db

import com.google.gson.Gson
import com.google.gson.reflect.TypeToken

/**
 * Map<String,String> <-> JSON 转换工具。
 *
 * 说明：实体本身以 String 存 JSON（valuesJson），仓库层负责解析，
 * 因此这里**不**注册 Room 的泛型 TypeConverter，避免 Room 对参数化类型的
 * 兼容性问题；这里只提供纯工具方法。
 */
object Converters {

    private val gson = Gson()
    private val mapType = object : TypeToken<Map<String, String>>() {}.type

    fun mapToJson(map: Map<String, String>): String = gson.toJson(map)

    fun jsonToMap(json: String?): Map<String, String> {
        if (json.isNullOrBlank()) return emptyMap()
        return try {
            val parsed = gson.fromJson<Map<String, String>>(json, mapType)
            parsed ?: emptyMap()
        } catch (e: Exception) {
            // 数据损坏时退化为空表，不阻塞页面
            emptyMap()
        }
    }
}