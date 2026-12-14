package com.mudlog.data.print

import java.io.ByteArrayOutputStream
import java.nio.charset.Charset

/**
 * ESC/POS 小票指令拼接工具（针对 58mm 热敏机，可打印宽度 48mm）。
 *
 * 约定：
 * - 字体 A 每行 32 个半角字符（16 个汉字），所以按"列"计算换行时，ASCII 记 1 列、汉字记 2 列。
 * - 文本统一用 GBK 编码：MPT-II 及同类国产热敏机的内置中文码表为 GBK/GB2312，
 *   用 UTF-8 打出来会是乱码。
 */
object EscPos {

    /** 每行可容纳的列数（半角字符数） */
    const val LINE_WIDTH = 32

    private val GBK: Charset = Charset.forName("GBK")

    // ---------------- 基础指令 ----------------

    /** 初始化打印机（清空缓冲区、恢复默认设置） */
    fun initialize(): ByteArray = byteArrayOf(0x1B, 0x40)

    /** 居中 */
    fun centerOn(): ByteArray = byteArrayOf(0x1B, 0x61, 0x01)

    /** 取消居中（左对齐） */
    fun centerOff(): ByteArray = byteArrayOf(0x1B, 0x61, 0x00)

    /** 左对齐（等同取消居中，语义化别名） */
    fun alignLeft(): ByteArray = centerOff()

    /** 加粗开 */
    fun boldOn(): ByteArray = byteArrayOf(0x1B, 0x45, 0x01)

    /** 加粗关 */
    fun boldOff(): ByteArray = byteArrayOf(0x1B, 0x45, 0x00)

    /** 一行文本（GBK 编码 + 0x0A 换行），不自动折行 */
    fun text(line: String): ByteArray {
        val body = line.toByteArray(GBK)
        val out = ByteArrayOutputStream(body.size + 1)
        out.write(body)
        out.write(0x0A)
        return out.toByteArray()
    }

    /** 走纸 n 行（0~255） */
    fun feed(n: Int): ByteArray {
        val count = n.coerceIn(0, 255)
        return byteArrayOf(0x1B, 0x64, count.toByte())
    }

    /** 全切纸（GS V 0） */
    fun cut(): ByteArray = byteArrayOf(0x1D, 0x56, 0x00)

    /** 分隔线：一行 32 个 '-' */
    fun separator(): ByteArray = text("-".repeat(LINE_WIDTH))

    // ---------------- 小票组装 ----------------

    /**
     * 组装多张试验记录小票，每张记录一页。
     *
     * 版式：
     * ```
     *           试验记录本        <- 居中 + 加粗
     * --------------------------------
     * 记录：xxx
     * 日期：yyyy-MM-dd
     * 标签：值
     * ...
     * --------------------------------
     * ```
     * 全部记录结束后走纸 3 行并切纸。
     *
     * 三个列表按下标一一对应；长度不一致时按最长的一个遍历，缺的当空串处理（不崩溃）。
     */
    fun buildReceipts(
        recordNames: List<String>,
        recordDates: List<String>,
        recordLines: List<List<Pair<String, String>>>,
        title: String
    ): ByteArray {
        val out = ByteArrayOutputStream(1024)
        out.write(initialize())

        val count = maxOf(recordNames.size, recordDates.size, recordLines.size)
        if (count == 0) {
            out.write(textWrapped("没有可打印的记录"))
        } else {
            for (index in 0 until count) {
                val name = recordNames.getOrElse(index) { "" }
                val date = recordDates.getOrElse(index) { "" }
                val lines = recordLines.getOrElse(index) { emptyList() }

                out.write(centerOn())
                out.write(boldOn())
                out.write(textWrapped(title))
                out.write(boldOff())
                out.write(centerOff())

                out.write(separator())
                out.write(textWrapped("记录：${name.ifBlank { "-" }}"))
                out.write(textWrapped("日期：${date.ifBlank { "-" }}"))
                lines.forEach { (label, value) ->
                    out.write(textWrapped("$label：${value.ifBlank { "-" }}"))
                }
                out.write(separator())
            }
        }

        out.write(feed(3))
        out.write(cut())
        return out.toByteArray()
    }

    /** 测试小票：确认链路与中文编码是否正常 */
    fun buildTestPage(title: String): ByteArray {
        val out = ByteArrayOutputStream(256)
        out.write(initialize())

        out.write(centerOn())
        out.write(boldOn())
        out.write(textWrapped(title))
        out.write(boldOff())
        out.write(centerOff())

        out.write(separator())
        out.write(textWrapped("打印通道正常"))
        out.write(textWrapped("中文测试：钻井液试验记录"))
        out.write(textWrapped("时间：${nowText()}"))
        out.write(separator())

        out.write(feed(3))
        out.write(cut())
        return out.toByteArray()
    }

    // ---------------- 内部工具 ----------------

    /** 按 32 列软折行后逐行编码（含换行） */
    private fun textWrapped(line: String): ByteArray {
        val out = ByteArrayOutputStream(line.length * 2 + 8)
        wrapColumns(line).forEach { piece -> out.write(text(piece)) }
        return out.toByteArray()
    }

    /** 按显示宽度切分：ASCII 1 列，非 ASCII（GBK 双字节汉字）2 列 */
    private fun wrapColumns(line: String): List<String> {
        if (line.isEmpty()) return listOf("")
        val result = ArrayList<String>()
        val sb = StringBuilder()
        var width = 0
        for (ch in line) {
            val w = if (ch.code < 128) 1 else 2
            if (width + w > LINE_WIDTH && sb.isNotEmpty()) {
                result.add(sb.toString())
                sb.setLength(0)
                width = 0
            }
            sb.append(ch)
            width += w
        }
        if (sb.isNotEmpty()) result.add(sb.toString())
        return result
    }

    private fun nowText(): String {
        val format = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.getDefault())
        return format.format(java.util.Date())
    }
}
