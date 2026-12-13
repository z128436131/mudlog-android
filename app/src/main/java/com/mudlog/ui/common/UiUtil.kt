package com.mudlog.ui.common

import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalContext
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/** 时间戳 -> yyyy-MM-dd */
fun Long.toDateText(): String =
    SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(Date(this))

/** 解析 yyyy-MM-dd / yyyy/M/d，失败返回 null（用于 CSV 导入） */
fun parseDateText(text: String): Long? {
    val trimmed = text.trim()
    if (trimmed.isEmpty()) return null
    val patterns = listOf("yyyy-MM-dd", "yyyy/M/d", "yyyy-M-d")
    patterns.forEach { pattern ->
        val parsed = runCatching {
            val format = SimpleDateFormat(pattern, Locale.US)
            format.isLenient = false
            format.parse(trimmed)
        }.getOrNull()
        if (parsed != null) return parsed.time
    }
    return null
}

/**
 * Material3 DatePicker 的 selectedDateMillis 是"UTC 当天 0 点"，
 * 这里与本地日历日期互转，避免时区造成日期偏移一天。
 */
fun utcDayToLocalDay(utcMillis: Long): Long {
    val utc = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply { timeInMillis = utcMillis }
    val local = Calendar.getInstance()
    local.clear()
    local.set(
        utc.get(Calendar.YEAR),
        utc.get(Calendar.MONTH),
        utc.get(Calendar.DAY_OF_MONTH),
        0,
        0,
        0
    )
    local.set(Calendar.MILLISECOND, 0)
    return local.timeInMillis
}

/** 本地时间戳 -> DatePicker 需要的 UTC 当天 0 点 */
fun localDayToUtcDay(localMillis: Long): Long {
    val local = Calendar.getInstance().apply { timeInMillis = localMillis }
    val utc = Calendar.getInstance(TimeZone.getTimeZone("UTC"))
    utc.clear()
    utc.set(
        local.get(Calendar.YEAR),
        local.get(Calendar.MONTH),
        local.get(Calendar.DAY_OF_MONTH),
        0,
        0,
        0
    )
    utc.set(Calendar.MILLISECOND, 0)
    return utc.timeInMillis
}

/** 值与单位拼接：空值显示 "-" */
fun joinWithUnit(value: String, unit: String): String = when {
    value.isBlank() -> "-"
    unit.isBlank() -> value
    else -> "$value $unit"
}

/** 统一处理一次性提示：显示后立即回调清空，避免重复弹 */
@Composable
fun ShowToast(message: String?, onShown: () -> Unit) {
    val context = LocalContext.current
    LaunchedEffect(message) {
        if (!message.isNullOrBlank()) {
            Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
            onShown()
        }
    }
}