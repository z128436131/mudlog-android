package com.mudlog.data.calc

import com.mudlog.data.model.FieldConfig
import com.mudlog.data.model.FieldDef
import com.mudlog.data.model.FieldType
import java.math.BigDecimal
import java.math.RoundingMode

/**
 * 流变参数计算引擎（SPEC §4.4）。
 *
 * AV（表观粘度） = θ600 / 2
 * PV（塑性粘度） = θ600 − θ300
 * YP（动切力）   = 2·θ300 − θ600
 * RATIO（动塑比）= 0.511 × YP / PV（PV≠0，规范口径 B，单位 Pa/mPa·s）
 */
object CalcEngine {

    data class Derived(val av: Double?, val pv: Double?, val yp: Double?, val ratio: Double?)

    fun compute(r600: Double?, r300: Double?): Derived {
        if (r600 == null || r300 == null) return Derived(null, null, null, null)
        val av = r600 / 2.0
        val pv = r600 - r300
        val yp = 2.0 * r300 - r600
        // 规范口径 B：动塑比 = 0.511 × YP(lbf/100ft²) / PV(mPa·s)，量纲 Pa/mPa·s
        val ratio = if (pv != 0.0) 0.511 * yp / pv else null
        return Derived(av, pv, yp, ratio)
    }

    /** 从字段值 map 里取两个原始读数并计算 */
    fun derivedOf(values: Map<String, String>): Derived = compute(
        values[FieldConfig.KEY_R600]?.trim()?.toDoubleOrNull(),
        values[FieldConfig.KEY_R300]?.trim()?.toDoubleOrNull()
    )

    /** 统一格式化：最多两位小数，去掉尾零 */
    fun fmt(v: Double?): String {
        if (v == null) return ""
        val b = BigDecimal(v).setScale(2, RoundingMode.HALF_UP).stripTrailingZeros()
        return b.toPlainString()
    }
}

/**
 * 取某个字段的展示值：CALC 字段用实时计算，其余字段取存储值。
 * 编辑页、详情页、列表页、PDF、CSV 共用这一处逻辑，避免口径不一致。
 */
fun fieldDisplayValue(field: FieldDef, values: Map<String, String>): String {
    if (field.type != FieldType.CALC) return values[field.key].orEmpty()

    val d = CalcEngine.derivedOf(values)
    return when (field.calc.uppercase()) {
        FieldConfig.CALC_AV -> CalcEngine.fmt(d.av)
        FieldConfig.CALC_PV -> CalcEngine.fmt(d.pv)
        FieldConfig.CALC_YP -> CalcEngine.fmt(d.yp)
        FieldConfig.CALC_RATIO -> CalcEngine.fmt(d.ratio)
        else -> ""
    }
}

/** 带单位的展示文本：值为空返回 ""，否则 "值 单位" */
fun fieldDisplayWithUnit(field: FieldDef, values: Map<String, String>): String {
    val v = fieldDisplayValue(field, values)
    if (v.isBlank()) return ""
    return if (field.unit.isBlank()) v else "$v ${field.unit}"
}