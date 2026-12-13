package com.mudlog.data.io

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 用 PdfDocument + Canvas 生成 A4 PDF（595 x 842 pt）。
 * 中文直接使用 Paint 默认字体（系统字体已含中文），超出一页自动分页。
 * 生成的临时文件放在 context.cacheDir，文件名 mdlog_<时间戳>.pdf。
 */
class PdfBuilder(private val context: Context) {

    /** 一行「标签：值 单位」 */
    data class FieldLine(val label: String, val value: String, val unit: String)

    /** 一条记录块 */
    data class RecordBlock(val dateText: String, val nameText: String, val fields: List<FieldLine>)

    private val pageW = 595
    private val pageH = 842
    private val marginX = 40f
    private val marginTop = 40f
    private val marginBottom = 40f
    private val lineHeight = 18f
    private val blockGap = 14f

    /** 生成 PDF，返回文件 */
    fun build(blocks: List<RecordBlock>, docTitle: String = "钻井液试验记录"): File {
        val doc = PdfDocument()

        val titlePaint = makePaint(20f, Color.BLACK, bold = true)
        val metaPaint = makePaint(11f, Color.GRAY, bold = false)
        val namePaint = makePaint(14f, Color.BLACK, bold = true)
        val textPaint = makePaint(12f, Color.DKGRAY, bold = false)
        val dividerPaint = Paint().apply {
            isAntiAlias = true
            color = Color.LTGRAY
            strokeWidth = 1f
            style = Paint.Style.STROKE
        }

        val pager = PageManager(doc)
        pager.begin()

        // ---- 首页抬头 ----
        pager.canvas.drawText(docTitle, marginX, pager.y, titlePaint)
        pager.y += 24f
        val nowText = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date())
        pager.canvas.drawText("生成时间：$nowText    共 ${blocks.size} 条记录", marginX, pager.y, metaPaint)
        pager.y += 14f
        pager.canvas.drawLine(marginX, pager.y, pageW - marginX, pager.y, dividerPaint)
        pager.y += 20f

        val contentWidth = pageW - marginX * 2f

        // ---- 逐条记录 ----
        blocks.forEachIndexed { index, block ->
            pager.ensureSpace(lineHeight * 2f + blockGap)
            pager.canvas.drawText("${index + 1}. ${block.nameText}", marginX, pager.y, namePaint)
            pager.y += lineHeight
            pager.canvas.drawText("试验日期：${block.dateText}", marginX, pager.y, textPaint)
            pager.y += lineHeight

            block.fields.forEach { field ->
                val valueText = when {
                    field.value.isBlank() -> "-"
                    field.unit.isBlank() -> field.value
                    else -> "${field.value} ${field.unit}"
                }
                val text = "${field.label}：$valueText"
                val lines = wrapText(textPaint, text, contentWidth)
                lines.forEach { line ->
                    pager.ensureSpace(lineHeight)
                    pager.canvas.drawText(line, marginX + 8f, pager.y, textPaint)
                    pager.y += lineHeight
                }
            }

            pager.y += blockGap
        }

        pager.finish()

        val outFile = File(context.cacheDir, "mdlog_${System.currentTimeMillis()}.pdf")
        try {
            FileOutputStream(outFile).use { stream ->
                doc.writeTo(stream)
            }
        } finally {
            doc.close()
        }
        return outFile
    }

    private fun makePaint(size: Float, color: Int, bold: Boolean): Paint = Paint().apply {
        isAntiAlias = true
        textSize = size
        this.color = color
        typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
    }

    /** 按宽度折行（逐字符测量，重活不多，足够用） */
    private fun wrapText(paint: Paint, text: String, maxWidth: Float): List<String> {
        if (text.isEmpty()) return listOf("")
        val out = ArrayList<String>()
        val line = StringBuilder()
        var i = 0
        while (i < text.length) {
            line.append(text[i])
            if (line.length > 1 && paint.measureText(line.toString()) > maxWidth) {
                line.setLength(line.length - 1)
                out.add(line.toString())
                line.setLength(0)
                // 不放 i，当前字符进入下一行
            } else {
                i++
            }
        }
        if (line.isNotEmpty()) out.add(line.toString())
        return out
    }

    /** 分页管理：负责 startPage / finishPage 与当前绘制游标 y */
    private inner class PageManager(private val doc: PdfDocument) {
        private var pageNo = 0
        private var current: PdfDocument.Page? = null

        lateinit var canvas: Canvas
        var y: Float = 0f

        fun begin() {
            pageNo++
            val info = PdfDocument.PageInfo.Builder(pageW, pageH, pageNo).create()
            val page = doc.startPage(info)
            current = page
            canvas = page.canvas
            y = marginTop
        }

        fun newPage() {
            finish()
            begin()
        }

        fun ensureSpace(needed: Float) {
            if (y + needed > pageH - marginBottom) newPage()
        }

        fun finish() {
            current?.let { doc.finishPage(it) }
            current = null
        }
    }
}