package com.mudlog.data.repo

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.mudlog.data.model.FieldConfig
import com.mudlog.data.model.FieldDef
import com.mudlog.data.model.FieldType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.util.UUID

/** DataStore 单例委托（必须写在文件顶层） */
private val Context.fieldConfigStore by preferencesDataStore(name = "mudlog_field_config")

/**
 * 字段配置仓库：
 * - 用 DataStore Preferences 以 JSON 形式保存 List<FieldDef>
 * - 首次无数据时写入默认内置字段
 * - 提供增删、显隐、上下移动等纯函数式列表工具（不直接写库）
 */
class FieldConfigRepository(context: Context) {

    private val appContext = context.applicationContext
    private val gson = Gson()
    private val listType = object : TypeToken<List<FieldDef>>() {}.type
    private val key = stringPreferencesKey("field_config_json")
    private val keySpec = booleanPreferencesKey("spec_enabled")
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** 字段配置流：无数据时直接给默认值，避免首帧空白 */
    val config: Flow<List<FieldDef>> = appContext.fieldConfigStore.data.map { prefs ->
        val json = prefs[key]
        if (json.isNullOrBlank()) {
            FieldConfig.defaults()
        } else {
            FieldConfig.mergeWithDefaults(decode(json))
        }
    }

    init {
        // 首次启动把默认配置真正落盘（之后所有修改都基于存储内容）
        scope.launch { ensureSeeded() }
    }

    /** 规范比对开关：默认开启（关闭后录入页/详情页只显示数值） */
    val specEnabled: Flow<Boolean> = appContext.fieldConfigStore.data.map { prefs ->
        prefs[keySpec] ?: true
    }

    suspend fun setSpecEnabled(enabled: Boolean) {
        appContext.fieldConfigStore.edit { mutable ->
            mutable[keySpec] = enabled
        }
    }

    private suspend fun ensureSeeded() {
        val prefs = appContext.fieldConfigStore.data.first()
        if (prefs[key].isNullOrBlank()) {
            appContext.fieldConfigStore.edit { mutable ->
                mutable[key] = gson.toJson(FieldConfig.defaults())
            }
        }
    }

    private fun decode(json: String): List<FieldDef> = try {
        val list = gson.fromJson<List<FieldDef>>(json, listType)
        list ?: emptyList()
    } catch (e: Exception) {
        emptyList()
    }

    /** 保存整份配置：按传入列表顺序重排 order，保证顺序稳定 */
    suspend fun save(list: List<FieldDef>) {
        val normalized = list.mapIndexed { index, def -> def.copy(order = (index + 1) * 10) }
        appContext.fieldConfigStore.edit { mutable ->
            mutable[key] = gson.toJson(normalized)
        }
    }

    // ---------------- 列表工具 ----------------

    /** 下一个可用 order */
    fun nextOrder(list: List<FieldDef>): Int = (list.maxOfOrNull { it.order } ?: 0) + 10

    /** 追加一个自定义字段（key = custom_<uuid>） */
    fun addCustom(list: List<FieldDef>, label: String, type: FieldType, unit: String): List<FieldDef> {
        if (type == FieldType.CALC) return list
        val trimmed = label.trim()
        if (trimmed.isEmpty()) return list
        val def = FieldDef(
            key = "custom_" + UUID.randomUUID().toString(),
            label = trimmed,
            type = type,
            unit = unit.trim(),
            calc = "",
            visible = true,
            isBuiltin = false,
            order = nextOrder(list)
        )
        return list + def
    }

    /** 删除自定义字段（内置字段不可删） */
    fun deleteCustom(list: List<FieldDef>, key: String): List<FieldDef> =
        list.filterNot { it.key == key && !it.isBuiltin }

    /** 切换显隐 */
    fun toggleVisible(list: List<FieldDef>, key: String): List<FieldDef> =
        list.map { if (it.key == key) it.copy(visible = !it.visible) else it }

    /** 上移 / 下移（delta = -1 上移，+1 下移） */
    fun move(list: List<FieldDef>, key: String, delta: Int): List<FieldDef> {
        val sorted = list.sortedBy { it.order }.toMutableList()
        val index = sorted.indexOfFirst { it.key == key }
        if (index < 0) return list
        val target = (index + delta).coerceIn(0, sorted.size - 1)
        if (target == index) return list
        val item = sorted.removeAt(index)
        sorted.add(target, item)
        return renumber(sorted)
    }

    private fun renumber(list: List<FieldDef>): List<FieldDef> =
        list.mapIndexed { index, def -> def.copy(order = (index + 1) * 10) }
}