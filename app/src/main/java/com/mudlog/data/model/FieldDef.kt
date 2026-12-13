package com.mudlog.data.model

/**
 * 字段定义：整份配置会被 Gson 序列化成 JSON 存入 DataStore。
 *
 * @param key       唯一键。内置字段用固定英文键（如 reading600）；自定义字段为 custom_<uuid>
 * @param label     中文显示名
 * @param type      字段类型
 * @param unit      单位（CALC 字段也带单位，如 mPa·s）
 * @param calc      仅 CALC 使用：AV / PV / YP / RATIO
 * @param visible   是否在录入/详情/导出中出现
 * @param isBuiltin 内置字段不可删除
 * @param order     显示顺序，升序排列（步长 10）
 */
data class FieldDef(
    val key: String,
    val label: String,
    val type: FieldType,
    val unit: String = "",
    val calc: String = "",
    val visible: Boolean = true,
    val isBuiltin: Boolean = true,
    val order: Int = 0
)