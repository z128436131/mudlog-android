package com.mudlog.data.model

/**
 * 内置字段定义与配置合并逻辑。
 * 内置字段清单严格对应 SPEC §4.3（key / 中文名 / 类型 / 单位 / 默认可见 / 默认顺序）。
 */
object FieldConfig {

    // ---- 内置字段 key（避免各处硬编码字符串写错）----
    const val KEY_R600 = "reading600"
    const val KEY_R300 = "reading300"
    const val KEY_RATIO = "ratio"
    const val KEY_AV = "av"
    const val KEY_PV = "pv"
    const val KEY_YP = "yp"
    const val KEY_FILTRATE = "filtrate"
    const val KEY_SWELLING = "swelling"
    const val KEY_COLLOID = "colloid"
    const val KEY_MATERIAL = "material"
    const val KEY_REMARK = "remark"

    // ---- CALC 字段的计算标识 ----
    const val CALC_AV = "AV"
    const val CALC_PV = "PV"
    const val CALC_YP = "YP"
    const val CALC_RATIO = "RATIO"

    /** 默认内置字段列表（后 5 个为默认隐藏的扩展字段，与网页版口径一致） */
    fun defaults(): List<FieldDef> = listOf(
        FieldDef(KEY_R600, "黏度(600 r/min)", FieldType.NUMBER, "mPa·s", "", true, true, 10),
        FieldDef(KEY_R300, "黏度(300 r/min)", FieldType.NUMBER, "mPa·s", "", true, true, 20),
        FieldDef(KEY_RATIO, "动塑比", FieldType.CALC, "Pa/mPa·s", CALC_RATIO, true, true, 30),
        FieldDef(KEY_AV, "表观粘度", FieldType.CALC, "mPa·s", CALC_AV, false, true, 40),
        FieldDef(KEY_PV, "塑性粘度", FieldType.CALC, "mPa·s", CALC_PV, false, true, 50),
        FieldDef(KEY_YP, "动切力", FieldType.CALC, "lbf/100ft²", CALC_YP, false, true, 60),
        FieldDef(KEY_FILTRATE, "滤失率", FieldType.NUMBER, "ml", "", true, true, 70),
        FieldDef(KEY_SWELLING, "膨胀容", FieldType.NUMBER, "mL/g", "", true, true, 80),
        FieldDef(KEY_COLLOID, "胶质价", FieldType.NUMBER, "mL/15g", "", true, true, 90),
        FieldDef(KEY_MATERIAL, "原料", FieldType.TEXT, "", "", true, true, 100),
        FieldDef(KEY_REMARK, "备注", FieldType.TEXT, "", "", true, true, 110),
        FieldDef("absorb", "吸蓝量", FieldType.NUMBER, "g/100g", "", false, true, 120),
        FieldDef("moisture", "水分", FieldType.NUMBER, "%", "", false, true, 130),
        FieldDef("ph", "pH", FieldType.NUMBER, "", "", false, true, 140),
        FieldDef("residue", "粒度(筛余,75μm)", FieldType.NUMBER, "%", "", false, true, 150),
        FieldDef("sand", "含砂量", FieldType.NUMBER, "%", "", false, true, 160)
    )

    /**
     * 合并读取到的配置：
     * 1) 补齐缺失的内置字段（防止旧数据缺字段）；
     * 2) 内置字段的 label / unit / type / calc / isBuiltin 以代码为准（旧数据自动迁移到新名称与单位）；
     *    order 与 visible 保留用户设定；
     * 3) 自定义字段原样保留；
     * 4) 统一按 order 升序（Kotlin sortedBy 稳定排序）。
     */
    fun mergeWithDefaults(stored: List<FieldDef>): List<FieldDef> {
        val byKey = HashMap<String, FieldDef>()
        stored.forEach { byKey[it.key] = it }

        val builtins = defaults()
        val result = ArrayList<FieldDef>(builtins.size + stored.size)

        builtins.forEach { def ->
            val old = byKey[def.key]
            result += if (old == null) {
                def
            } else {
                old.copy(
                    label = def.label,
                    type = def.type,
                    unit = def.unit,
                    calc = def.calc,
                    isBuiltin = true
                )
            }
        }

        val builtinKeys = builtins.map { it.key }.toSet()
        stored.forEach { f ->
            if (!builtinKeys.contains(f.key)) result += f.copy(isBuiltin = false)
        }

        return result.sortedBy { it.order }
    }
}