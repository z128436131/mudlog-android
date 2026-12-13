package com.mudlog.data.io

import android.content.Context
import android.net.Uri

/**
 * 自写的 CSV 工具（不依赖 OpenCSV）。
 *
 * 写：首字符写 UTF-8 BOM（\uFEFF），保证 Excel 打开中文不乱码；行尾 CRLF；
 *    单元格含逗号 / 双引号 / 换行时用双引号包裹，内部双引号加倍。
 * 读：支持引号包裹、双引号转义、CRLF 与 LF 混用、结尾无换行。
 */
object CsvUtil {

    private const val BOM = '\uFEFF'
    private const val CRLF = "\r\n"

    /** 生成 CSV 文本（含 BOM） */
    fun build(header: List<String>, rows: List<List<String>>): String {
        val sb = StringBuilder()
        sb.append(BOM)
        sb.append(header.joinToString(",") { escape(it) }).append(CRLF)
        rows.forEach { row ->
            sb.append(row.joinToString(",") { escape(it) }).append(CRLF)
        }
        return sb.toString()
    }

    private fun escape(cell: String): String {
        val needQuote = cell.indexOf(',') >= 0 ||
            cell.indexOf('"') >= 0 ||
            cell.indexOf('\n') >= 0 ||
            cell.indexOf('\r') >= 0
        if (!needQuote) return cell
        return "\"" + cell.replace("\"", "\"\"") + "\""
    }

    /** 解析 CSV 文本为二维表（已去掉 BOM） */
    fun parse(text: String): List<List<String>> {
        val source = if (text.startsWith("\uFEFF")) text.substring(1) else text
        val rows = ArrayList<List<String>>()
        var row = ArrayList<String>()
        val field = StringBuilder()
        var inQuotes = false
        var i = 0

        while (i < source.length) {
            val c = source[i]

            if (inQuotes) {
                if (c == '"') {
                    if (i + 1 < source.length && source[i + 1] == '"') {
                        // 转义的双引号
                        field.append('"')
                        i += 2
                        continue
                    }
                    inQuotes = false
                    i++
                    continue
                }
                field.append(c)
                i++
                continue
            }

            when (c) {
                '"' -> {
                    inQuotes = true
                    i++
                }

                ',' -> {
                    row.add(field.toString())
                    field.setLength(0)
                    i++
                }

                '\r' -> {
                    i += if (i + 1 < source.length && source[i + 1] == '\n') 2 else 1
                    row.add(field.toString())
                    field.setLength(0)
                    rows.add(row)
                    row = ArrayList()
                }

                '\n' -> {
                    i++
                    row.add(field.toString())
                    field.setLength(0)
                    rows.add(row)
                    row = ArrayList()
                }

                else -> {
                    field.append(c)
                    i++
                }
            }
        }

        // 收尾：文件末尾没有换行时补最后一行；纯空行不产生额外行
        if (field.isNotEmpty() || row.isNotEmpty()) {
            row.add(field.toString())
            rows.add(row)
        }
        return rows
    }

    /** 把文本写入 SAF 选中的文件（UTF-8，覆盖写） */
    fun writeTo(context: Context, uri: Uri, text: String) {
        val stream = context.contentResolver.openOutputStream(uri, "wt")
            ?: throw IllegalStateException("无法写入所选文件")
        stream.use { it.write(text.toByteArray(Charsets.UTF_8)) }
    }

    /** 从 SAF 选中的文件读出文本（UTF-8） */
    fun readFrom(context: Context, uri: Uri): String {
        val stream = context.contentResolver.openInputStream(uri)
            ?: throw IllegalStateException("无法读取所选文件")
        return stream.use { it.readBytes().toString(Charsets.UTF_8) }
    }
}