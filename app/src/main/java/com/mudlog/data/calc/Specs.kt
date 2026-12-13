package com.mudlog.data.calc

/**
 * 各参数的规范参考范围（仅用于录入时的提示，不强制；可按实验室规程调整）。
 * min/max 为 null 表示该侧不设限。
 */
data class SpecRange(val label: String, val min: Double?, val max: Double?)

object Specs {

    fun rangeOf(key: String): SpecRange? = when (key) {
        "ratio"    -> SpecRange("参考 0.26~0.51", 0.26, 0.51)
        "filtrate" -> SpecRange("参考 ≤15 mL/30min", null, 15.0)
        "swelling" -> SpecRange("参考 ≥15（钠基）", 15.0, null)
        "colloid"  -> SpecRange("参考 ≥100（钠基）", 100.0, null)
        "av"       -> SpecRange("参考 10~40", 10.0, 40.0)
        "pv"       -> SpecRange("参考 6~30", 6.0, 30.0)
        "yp"       -> SpecRange("参考 5~20", 5.0, 20.0)
        else       -> null
    }

    /** 返回 (提示文本, 是否合格)；无参考范围或无数值时返回 null */
    fun evaluate(key: String, value: Double?): Pair<String, Boolean>? {
        if (value == null || value.isNaN()) return null
        val r = rangeOf(key) ?: return null
        val aboveMin = r.min == null || value >= r.min
        val belowMax = r.max == null || value <= r.max
        val pass = aboveMin && belowMax
        val verdict = when {
            pass -> "合格"
            r.max != null && value > r.max -> "偏高"
            else -> "偏低"
        }
        return "规范 ${r.label} · $verdict" to pass
    }
}
