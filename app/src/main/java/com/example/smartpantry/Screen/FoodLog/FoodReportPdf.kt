package com.example.smartpantry.Screen.FoodLog

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import java.io.ByteArrayOutputStream
import java.time.LocalDate
import kotlin.math.max
import androidx.compose.ui.graphics.toArgb
import com.example.smartpantry.ui.theme.ChartLight
import com.example.smartpantry.ui.theme.LightBorder
import com.example.smartpantry.ui.theme.LightCard
import com.example.smartpantry.ui.theme.LightMutedText
import com.example.smartpantry.ui.theme.LightOnPrimary
import com.example.smartpantry.ui.theme.LightPrimary
import com.example.smartpantry.ui.theme.LightText

object FoodReportPdf {


    data class Input(
        val periodLabel: String,
        val consumedText: String,
        val wastedText: String,
        val wastedCost: String,
        val categories: List<Pair<String, Double>>,
        val weeks: List<Triple<String, Double, Double>>,
        val months: List<Triple<String, Double, Double>>,
        val knownCostCount: Int = 0,
        val unknownCostCount: Int = 0
    )


    private const val W = 595
    private const val H = 842
    private const val M = 40f

    private val CONSUMED = LightPrimary.toArgb()          // teal
    private val WASTED = ChartLight[5].toArgb()           // terracotta
    private val ON_PRIMARY = LightOnPrimary.toArgb()      // header text
    private val INK = LightText.toArgb()
    private val MUTED = LightMutedText.toArgb()
    private val CARD = LightCard.toArgb()
    private val GRID = LightBorder.toArgb()
    private val PALETTE = ChartLight.map { it.toArgb() }.toIntArray()

    private fun paint(color: Int, size: Float = 12f, bold: Boolean = false) =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            textSize = size
            typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        }

    private fun stroke(color: Int, width: Float) =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            style = Paint.Style.STROKE
            strokeWidth = width
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }

    private fun fitted(color: Int, text: String, maxWidth: Float, startSize: Float): Paint {
        val p = paint(color, startSize, true)
        while (p.measureText(text) > maxWidth && p.textSize > 8f) p.textSize -= 0.5f
        return p
    }

    fun build(input: Input): ByteArray {
        val doc = PdfDocument()
        val page = doc.startPage(PdfDocument.PageInfo.Builder(W, H, 1).create())
        val c = page.canvas


        header(c, input)
        summary(c, input)
        donut(c, input.categories)
        bars(c, input.weeks)
        lines(c, input.months)

        costBreakdown(c, input)

        c.drawText("Created with SmartPantry", M, 830f, paint(MUTED, 10f))

        doc.finishPage(page)

        val out = ByteArrayOutputStream()
        doc.writeTo(out)
        doc.close()
        return out.toByteArray()
    }

    private fun header(c: Canvas, input: Input) {
        c.drawRect(0f, 0f, W.toFloat(), 84f, paint(CONSUMED))
        c.drawText("SmartPantry Food Report", M, 40f, paint(ON_PRIMARY, 22f, true))
        c.drawText("${input.periodLabel}  •  ${LocalDate.now()}", M, 64f, paint(ON_PRIMARY, 12f))
    }

    private fun summary(c: Canvas, input: Input) {
        val cw = (W - 2 * M - 24f) / 3f
        listOf(
            Triple("Consumed", input.consumedText, CONSUMED),
            Triple("Wasted", input.wastedText, WASTED),
            Triple("Estimated loss", input.wastedCost, WASTED)
        ).forEachIndexed { i, (label, value, color) ->
            val x = M + i * (cw + 12f)
            c.drawRoundRect(RectF(x, 104f, x + cw, 172f), 10f, 10f, paint(CARD))
            c.drawText(label, x + 12f, 126f, paint(MUTED, 11f))
            c.drawText(value, x + 12f, 154f, fitted(color, value, cw - 24f, 15f))
        }
    }

    private fun costBreakdown(c: Canvas, input: Input) {
        c.drawLine(
            M, 776f, W - M, 776f,
            stroke(GRID, 1f)
        )

        c.drawText(
            "Known cost records: ${input.knownCostCount}",
            M, 791f,
            paint(INK, 10f)
        )

        c.drawText(
            "Unknown cost records: ${input.unknownCostCount}",
            M + 250f, 791f,
            paint(INK, 10f)
        )

        if (input.unknownCostCount > 0) {
            c.drawText(
                "Some purchase costs are unknown. Actual financial loss may be higher.",
                M, 807f,
                paint(MUTED, 10f)
            )
        }
    }


    private fun sectionTitle(c: Canvas, text: String, y: Float) =
        c.drawText(text, M, y, paint(INK, 14f, true))

    private fun donut(c: Canvas, cats: List<Pair<String, Double>>) {
        sectionTitle(c, "Waste records by category", 204f)
        val total = cats.sumOf { it.second }
        if (total <= 0.0) {
            c.drawText("No wasted food records available.", M, 232f, paint(MUTED, 12f))
            return
        }
        val cx = M + 85f
        val cy = 295f
        val r = 58f
        val rect = RectF(cx - r, cy - r, cx + r, cy + r)
        var start = -90f
        cats.forEachIndexed { i, (_, v) ->
            val sweep = (v / total * 360).toFloat()
            c.drawArc(rect, start, sweep, false, stroke(PALETTE[i % PALETTE.size], 26f).apply { strokeCap = Paint.Cap.BUTT })
            start += sweep
        }
        cats.take(7).forEachIndexed { i, (name, v) ->
            val y = 240f + i * 22f
            c.drawRect(M + 200f, y - 10f, M + 212f, y + 2f, paint(PALETTE[i % PALETTE.size]))
            val pct = "%.0f".format(v / total * 100)
            c.drawText("${name.take(26)}   $pct%", M + 222f, y, paint(INK, 12f))
        }
    }

    private fun chartArea(c: Canvas, top: Float, bottom: Float) {
        for (i in 0..3) {
            val y = top + (bottom - top) * i / 3f
            c.drawLine(M, y, W - M, y, stroke(GRID, 1f))
        }
    }

    private fun legend(c: Canvas, y: Float) {
        c.drawRect(M, y - 9f, M + 10f, y + 1f, paint(CONSUMED))
        c.drawText("Consumed", M + 16f, y, paint(INK, 11f))
        c.drawRect(M + 90f, y - 9f, M + 100f, y + 1f, paint(WASTED))
        c.drawText("Wasted", M + 106f, y, paint(INK, 11f))
    }

    private fun bars(c: Canvas, weeks: List<Triple<String, Double, Double>>) {
        sectionTitle(c, "Weekly: consumed vs wasted records", 408f)
        val top = 424f
        val bottom = 534f
        chartArea(c, top, bottom)
        if (weeks.isEmpty()) return
        val maxV = weeks.maxOf { max(it.second, it.third) }.takeIf { it > 0 } ?: 1.0
        val slot = (W - 2 * M) / weeks.size
        val bar = slot / 3f
        weeks.forEachIndexed { i, (label, cons, waste) ->
            val x = M + i * slot
            val h1 = ((cons / maxV) * (bottom - top)).toFloat()
            val h2 = ((waste / maxV) * (bottom - top)).toFloat()
            c.drawRect(x + bar / 2, bottom - h1, x + bar * 1.5f, bottom, paint(CONSUMED))
            c.drawRect(x + bar * 1.5f, bottom - h2, x + bar * 2.5f, bottom, paint(WASTED))
            c.drawText(label.take(6), x + bar / 2, bottom + 14f, paint(MUTED, 9f))
        }
        legend(c, 566f)
    }

    private fun lines(c: Canvas, months: List<Triple<String, Double, Double>>) {
        sectionTitle(c, "Monthly: consumed vs wasted records", 606f)
        val top = 622f
        val bottom = 732f
        chartArea(c, top, bottom)
        if (months.isEmpty()) return
        val maxV = months.maxOf { max(it.second, it.third) }.takeIf { it > 0 } ?: 1.0
        val left = M + 12f
        val right = W - M - 12f
        val step = if (months.size > 1) (right - left) / (months.size - 1) else 0f

        fun series(color: Int, pick: (Triple<String, Double, Double>) -> Double) {
            val path = android.graphics.Path()
            months.forEachIndexed { i, m ->
                val x = if (months.size > 1) left + i * step else (left + right) / 2
                val y = bottom - ((pick(m) / maxV) * (bottom - top)).toFloat()
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                c.drawCircle(x, y, 3.5f, paint(color))
            }
            c.drawPath(path, stroke(color, 2f))
        }
        series(CONSUMED) { it.second }
        series(WASTED) { it.third }

        months.forEachIndexed { i, m ->
            val x = if (months.size > 1) left + i * step else (left + right) / 2
            c.drawText(m.first, x - 8f, bottom + 14f, paint(MUTED, 9f))
        }
        legend(c, 764f)
    }
}