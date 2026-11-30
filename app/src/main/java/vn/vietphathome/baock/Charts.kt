package vn.vietphathome.baock

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.view.MotionEvent
import android.view.View
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

const val COLOR_UP = 0xFF1B7F3B.toInt()
const val COLOR_DOWN = 0xFFC62828.toInt()
const val COLOR_BLUE = 0xFF1565C0.toInt()
const val COLOR_SELECT = 0xFFF9A825.toInt()
const val COLOR_TEXT = 0xFF14213D.toInt()
const val COLOR_MUTED = 0xFF55617A.toInt()
const val COLOR_BG = 0xFFF4F6FA.toInt()

fun Context.dp(v: Float): Float = v * resources.displayMetrics.density
fun Context.dpi(v: Int): Int = (v * resources.displayMetrics.density).roundToInt()

/** Biểu đồ nhỏ ở danh sách mã. */
class SparkView(ctx: Context) : View(ctx) {
    private var values: List<Double> = emptyList()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = ctx.dp(2f)
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
    }

    fun set(v: List<Double>, color: Int) {
        values = v
        paint.color = color
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        if (values.size < 2) return
        val mn = values.min()
        val mx = values.max()
        val range = if (mx - mn == 0.0) 1.0 else mx - mn
        val pad = paint.strokeWidth
        val w = width - 2 * pad
        val h = height - 2 * pad
        val path = Path()
        values.forEachIndexed { i, v ->
            val x = pad + w * i / (values.size - 1)
            val y = pad + h * (1 - ((v - mn) / range)).toFloat()
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        canvas.drawPath(path, paint)
    }
}

/** Biểu đồ đường giá đóng cửa; chạm vào biểu đồ để tích/bỏ tích ngày gần nhất. */
class LineChartView(ctx: Context) : View(ctx) {
    var closes: List<Double> = emptyList()
    var labels: List<String> = emptyList()
    var selected: Set<Int> = emptySet()
    var onPick: ((Int) -> Unit)? = null

    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; color = COLOR_BLUE; strokeWidth = ctx.dp(2.2f)
        strokeJoin = Paint.Join.ROUND
    }
    private val grid = Paint().apply { color = 0xFFE3E8F1.toInt(); strokeWidth = ctx.dp(1f) }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = COLOR_MUTED; textSize = ctx.dp(10f) }
    private val dotFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
    private val dotSel = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = COLOR_SELECT }
    private val dotStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; color = COLOR_BLUE; strokeWidth = ctx.dp(2f)
    }

    private val left get() = context.dp(44f)
    private val right get() = context.dp(10f)
    private val top get() = context.dp(10f)
    private val bottom get() = context.dp(22f)

    private fun xAt(i: Int): Float {
        val w = width - left - right
        return if (closes.size <= 1) left + w / 2 else left + w * i / (closes.size - 1)
    }

    override fun onDraw(canvas: Canvas) {
        if (closes.isEmpty()) return
        val mn = closes.min()
        val mx = closes.max()
        val range = if (mx - mn == 0.0) 1.0 else mx - mn
        val h = height - top - bottom
        fun yAt(v: Double) = top + h * (1 - ((v - mn) / range)).toFloat()

        for (k in 0..2) {
            val v = mn + range * k / 2
            val y = yAt(v)
            canvas.drawLine(left, y, width - right, y, grid)
            canvas.drawText(Fmt.money(v), 0f, y + text.textSize / 3, text)
        }
        val path = Path()
        closes.forEachIndexed { i, v -> if (i == 0) path.moveTo(xAt(i), yAt(v)) else path.lineTo(xAt(i), yAt(v)) }
        canvas.drawPath(path, line)

        val showDots = closes.size <= 40
        closes.forEachIndexed { i, v ->
            if (i in selected) {
                canvas.drawCircle(xAt(i), yAt(v), context.dp(6f), dotSel)
                canvas.drawCircle(xAt(i), yAt(v), context.dp(6f), dotStroke)
            } else if (showDots) {
                canvas.drawCircle(xAt(i), yAt(v), context.dp(3.5f), dotFill)
                canvas.drawCircle(xAt(i), yAt(v), context.dp(3.5f), dotStroke)
            }
        }
        // Nhãn ngày: đầu, giữa, cuối
        if (labels.isNotEmpty()) {
            val idx = listOf(0, labels.size / 2, labels.size - 1).distinct()
            idx.forEach { i ->
                val tw = text.measureText(labels[i])
                val x = (xAt(i) - tw / 2).coerceIn(left - tw / 2, width - tw)
                canvas.drawText(labels[i], x, height - context.dp(6f), text)
            }
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (closes.isEmpty()) return false
        if (event.action == MotionEvent.ACTION_UP) {
            var best = 0
            var bestD = Float.MAX_VALUE
            for (i in closes.indices) {
                val d = abs(xAt(i) - event.x)
                if (d < bestD) { bestD = d; best = i }
            }
            onPick?.invoke(best)
            performClick()
        }
        return true
    }

    override fun performClick(): Boolean = super.performClick()
}

/** Biểu đồ cột % tăng/giảm mỗi phiên. */
class BarChartView(ctx: Context) : View(ctx) {
    var pcts: List<Double> = emptyList()
    var selected: Set<Int> = emptySet()

    private val up = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = COLOR_UP }
    private val down = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = COLOR_DOWN }
    private val sel = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = COLOR_SELECT }
    private val axis = Paint().apply { color = 0xFF9AA6BC.toInt(); strokeWidth = ctx.dp(1f) }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = ctx.dp(9f); textAlign = Paint.Align.CENTER; isFakeBoldText = true
    }
    private val scaleText = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = COLOR_MUTED; textSize = ctx.dp(10f) }

    override fun onDraw(canvas: Canvas) {
        if (pcts.isEmpty()) return
        val left = context.dp(44f)
        val right = context.dp(10f)
        val labelSpace = context.dp(14f)
        val mid = height / 2f
        val half = mid - labelSpace
        val maxAbs = max(1.0, pcts.maxOf { abs(it) })
        val slot = (width - left - right) / pcts.size
        val bw = max(context.dp(1f), slot * 0.7f)
        canvas.drawLine(left, mid, width - right, mid, axis)
        canvas.drawText(Fmt.pct(maxAbs), 0f, labelSpace + scaleText.textSize / 2, scaleText)
        canvas.drawText(Fmt.pct(-maxAbs), 0f, height - labelSpace + scaleText.textSize / 2, scaleText)
        val showLabels = pcts.size <= 12
        pcts.forEachIndexed { i, p ->
            val h = (abs(p) / maxAbs * half).toFloat().coerceAtLeast(context.dp(1.5f))
            val cx = left + slot * i + slot / 2
            val paint = if (i in selected) sel else if (p >= 0) up else down
            if (p >= 0) canvas.drawRect(cx - bw / 2, mid - h, cx + bw / 2, mid, paint)
            else canvas.drawRect(cx - bw / 2, mid, cx + bw / 2, mid + h, paint)
            if (showLabels) {
                text.color = if (p >= 0) COLOR_UP else COLOR_DOWN
                val s = String.format(java.util.Locale("vi", "VN"), "%+.1f", p)
                val y = if (p >= 0) mid - h - context.dp(3f) else mid + h + text.textSize
                canvas.drawText(s, cx, y, text)
            }
        }
    }
}
