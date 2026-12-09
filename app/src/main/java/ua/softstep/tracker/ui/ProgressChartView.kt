package ua.softstep.tracker.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import android.util.AttributeSet
import android.view.View
import ua.softstep.tracker.data.ExerciseHistoryPoint
import java.time.format.DateTimeFormatter
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

class ProgressChartView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private var points: List<ExerciseHistoryPoint> = emptyList()
    private var showTotalVolume: Boolean = false
    private var unitLabel: String = ""
    private var colors: ThemeColors = ThemeManager.resolve(context)

    private val dateFmt = DateTimeFormatter.ofPattern("dd.MM")

    private val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = UiHelpers.dp(context, 1).toFloat()
        pathEffect = DashPathEffect(floatArrayOf(8f, 8f), 0f)
    }

    private val axisTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = UiHelpers.dp(context, 10).toFloat()
    }

    private val valueLabelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = UiHelpers.dp(context, 10).toFloat()
        textAlign = Paint.Align.CENTER
        isFakeBoldText = true
    }

    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = UiHelpers.dp(context, 3).toFloat()
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    private val dotCenterPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    private val emptyTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = UiHelpers.dp(context, 13).toFloat()
        textAlign = Paint.Align.CENTER
    }

    fun setData(
        history: List<ExerciseHistoryPoint>,
        totalVolumeMode: Boolean,
        unit: String,
        themeColors: ThemeColors
    ) {
        points = history.takeLast(24)
        showTotalVolume = totalVolumeMode
        unitLabel = unit
        colors = themeColors
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        gridPaint.color = colors.border
        axisTextPaint.color = colors.textMuted
        valueLabelPaint.color = colors.textPrimary
        linePaint.color = colors.accent
        dotCenterPaint.color = colors.surface
        emptyTextPaint.color = colors.textSecondary

        if (points.isEmpty()) {
            canvas.drawText(
                "Виконайте вправу, щоб побачити графік прогресу",
                w / 2f,
                h / 2f,
                emptyTextPaint
            )
            return
        }

        val padLeft = UiHelpers.dp(context, 38).toFloat()
        val padRight = UiHelpers.dp(context, 18).toFloat()
        val padTop = UiHelpers.dp(context, 24).toFloat()
        val padBottom = UiHelpers.dp(context, 28).toFloat()

        val chartW = (w - padLeft - padRight).coerceAtLeast(10f)
        val chartH = (h - padTop - padBottom).coerceAtLeast(10f)
        val bottomY = padTop + chartH

        val values = points.map { if (showTotalVolume) it.totalVolume else it.targetPerSet }
        val rawMin = values.minOrNull() ?: 0
        val rawMax = values.maxOrNull() ?: 1

        val minVal = max(0, min(rawMin - 1, (rawMin * 0.8f).toInt()))
        val maxVal = max(rawMax + 1, ceil(rawMax * 1.15f).toInt())
        val range = max(1, maxVal - minVal)

        // Draw 4 horizontal dashed grid lines + Y labels
        axisTextPaint.textAlign = Paint.Align.RIGHT
        val gridSteps = 3
        for (i in 0..gridSteps) {
            val ratio = i.toFloat() / gridSteps
            val y = bottomY - ratio * chartH
            val labelVal = minVal + (range * ratio).toInt()
            canvas.drawLine(padLeft, y, padLeft + chartW, y, gridPaint)
            canvas.drawText(
                labelVal.toString(),
                padLeft - UiHelpers.dp(context, 6),
                y + UiHelpers.dp(context, 3),
                axisTextPaint
            )
        }

        // Compute coordinates
        val coords = points.mapIndexed { idx, pt ->
            val x = if (points.size == 1) {
                padLeft + chartW / 2f
            } else {
                padLeft + (idx.toFloat() / (points.size - 1)) * chartW
            }
            val v = if (showTotalVolume) pt.totalVolume else pt.targetPerSet
            val y = bottomY - ((v - minVal).toFloat() / range) * chartH
            Triple(x, y, pt)
        }

        // Draw smooth line + soft gradient fill when >= 2 points
        if (coords.size >= 2) {
            val linePath = Path()
            val fillPath = Path()

            linePath.moveTo(coords[0].first, coords[0].second)
            fillPath.moveTo(coords[0].first, bottomY)
            fillPath.lineTo(coords[0].first, coords[0].second)

            for (i in 0 until coords.size - 1) {
                val (x1, y1, _) = coords[i]
                val (x2, y2, _) = coords[i + 1]
                val cx = (x1 + x2) / 2f
                linePath.cubicTo(cx, y1, cx, y2, x2, y2)
                fillPath.cubicTo(cx, y1, cx, y2, x2, y2)
            }

            fillPath.lineTo(coords.last().first, bottomY)
            fillPath.close()

            val topAlpha = Color.argb(
                if (colors.isDark) 75 else 55,
                Color.red(colors.accent),
                Color.green(colors.accent),
                Color.blue(colors.accent)
            )
            val bottomAlpha = Color.argb(
                0,
                Color.red(colors.accent),
                Color.green(colors.accent),
                Color.blue(colors.accent)
            )
            fillPaint.shader = LinearGradient(0f, padTop, 0f, bottomY, topAlpha, bottomAlpha, Shader.TileMode.CLAMP)
            canvas.drawPath(fillPath, fillPaint)
            canvas.drawPath(linePath, linePaint)
        }

        // Draw points, value labels, and date labels
        val outerR = UiHelpers.dp(context, 5).toFloat()
        val innerR = UiHelpers.dp(context, 2).toFloat()
        val dateLabelStride = max(1, ceil(coords.size / 5.0).toInt())
        val valueLabelStride = max(1, ceil(coords.size / 7.0).toInt())

        axisTextPaint.textAlign = Paint.Align.CENTER

        coords.forEachIndexed { idx, (x, y, pt) ->
            val pointColor = when {
                pt.isCalibration -> colors.optionalText
                pt.isEasyDay -> colors.easyAccent
                else -> colors.accent
            }
            dotPaint.color = pointColor
            canvas.drawCircle(x, y, outerR, dotPaint)
            canvas.drawCircle(x, y, innerR, dotCenterPaint)

            val showVal = idx == 0 || idx == coords.lastIndex || idx % valueLabelStride == 0
            if (showVal) {
                val v = if (showTotalVolume) pt.totalVolume else pt.targetPerSet
                canvas.drawText(v.toString(), x, y - UiHelpers.dp(context, 9), valueLabelPaint)
            }

            val showDate = idx == 0 || idx == coords.lastIndex || idx % dateLabelStride == 0
            if (showDate) {
                canvas.drawText(
                    pt.date.format(dateFmt),
                    x,
                    bottomY + UiHelpers.dp(context, 18),
                    axisTextPaint
                )
            }
        }
    }
}
