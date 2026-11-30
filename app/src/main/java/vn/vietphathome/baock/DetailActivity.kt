package vn.vietphathome.baock

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.Button
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/** Một dòng trong bảng giá từng ngày. */
data class DayItem(
    val index: Int,          // vị trí trong toàn bộ lịch sử
    val bar: Bar,
    val diff: Double,        // tăng/giảm so với phiên trước (nghìn đồng)
    val pct: Double,
)

class DetailActivity : BaseActivity() {

    private lateinit var symbol: String
    private var all: List<Bar> = emptyList()
    private var diffs: DoubleArray = DoubleArray(0)
    private var pcts: DoubleArray = DoubleArray(0)
    private var range = 0
    private val selected = sortedSetOf<Int>()   // vị trí trong `all`

    private val rangeNames = listOf("10 phiên", "1 tháng", "6 tháng", "1 năm", "3 năm")
    private val rangeButtons = mutableListOf<Button>()

    private lateinit var txtPrice: TextView
    private lateinit var txtChange: TextView
    private lateinit var txtStatus: TextView
    private lateinit var lineChart: LineChartView
    private lateinit var barChart: BarChartView
    private lateinit var cmpLine: TextView
    private lateinit var cmpPct: TextView
    private lateinit var cmpMoney: TextView
    private lateinit var dayAdapter: DayAdapter
    private var visibleStart = 0      // vị trí đầu của khoảng đang xem trong `all`

    private val dmy = DateTimeFormatter.ofPattern("dd/MM/yy")
    private val dm = DateTimeFormatter.ofPattern("dd/MM")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        symbol = intent.getStringExtra("symbol") ?: "FPT"
        title = "Chi tiết $symbol"

        val list = ListView(this).apply {
            setBackgroundColor(COLOR_BG)
            divider = null
            setPadding(0, 0, 0, dpi(20))
            clipToPadding = false
        }
        list.addHeaderView(buildHeader(), null, false)
        dayAdapter = DayAdapter(this)
        list.adapter = dayAdapter
        list.setOnItemClickListener { parent, _, pos, _ ->
            val item = parent.getItemAtPosition(pos) as? DayItem ?: return@setOnItemClickListener
            toggle(item.index)
        }
        setContentView(list)
        load()
    }

    private fun card(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = GradientDrawable().apply { setColor(Color.WHITE); cornerRadius = dp(14f) }
        setPadding(dpi(12), dpi(12), dpi(12), dpi(10))
    }

    private fun lp(top: Int = 12) = LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
    ).apply { setMargins(dpi(16), dpi(top), dpi(16), 0) }

    private fun label(text: String, size: Float, color: Int, bold: Boolean = false) = TextView(this).apply {
        this.text = text
        textSize = size
        setTextColor(color)
        if (bold) setTypeface(null, Typeface.BOLD)
    }

    private fun buildHeader(): View {
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

        // Phần đầu: mã, giá, thay đổi so với phiên trước
        val top = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(COLOR_BLUE)
            setPadding(dpi(16), dpi(4), dpi(16), dpi(16))
        }
        val nav = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        fun navBtn(t: String, desc: String, onTap: () -> Unit) = TextView(this).apply {
            text = t
            contentDescription = desc
            textSize = 18f
            setTextColor(Color.WHITE)
            setTypeface(null, Typeface.BOLD)
            gravity = Gravity.CENTER
            minWidth = dpi(48)
            minHeight = dpi(44)
            setOnClickListener { onTap() }
        }
        nav.addView(navBtn("←  Danh sách", "Quay lại danh sách") { finish() }.apply { textSize = 15f; gravity = Gravity.CENTER_VERTICAL })
        nav.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
        nav.addView(navBtn("A−", "Thu nhỏ") { zoomBy(-0.1f) })
        nav.addView(navBtn("A+", "Phóng to") { zoomBy(0.1f) })
        top.addView(nav)
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.BOTTOM }
        row.addView(label(symbol, 26f, Color.WHITE, true), LinearLayout.LayoutParams(0, -2, 1f))
        txtPrice = label("…", 26f, Color.WHITE, true)
        row.addView(txtPrice)
        top.addView(row)
        txtChange = label("", 13f, COLOR_UP, true).apply {
            setPadding(dpi(8), dpi(3), dpi(8), dpi(3))
            background = GradientDrawable().apply { setColor(Color.WHITE); cornerRadius = dp(8f) }
        }
        top.addView(txtChange, LinearLayout.LayoutParams(-2, -2).apply { gravity = Gravity.END; topMargin = dpi(6) })
        root.addView(top)

        // Nút chọn khoảng thời gian
        val tabs = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        rangeNames.forEachIndexed { i, name ->
            val b = Button(this).apply {
                text = name
                isAllCaps = false
                textSize = 12f
                minWidth = 0
                minimumWidth = 0
                setPadding(0, 0, 0, 0)
                stateListAnimator = null
                setOnClickListener { range = i; refresh() }
            }
            rangeButtons += b
            tabs.addView(b, LinearLayout.LayoutParams(0, dpi(44), 1f).apply { setMargins(dpi(3), 0, dpi(3), 0) })
        }
        root.addView(tabs, lp(14).apply { setMargins(dpi(13), dpi(14), dpi(13), 0) })

        txtStatus = label("Đang tải dữ liệu…", 13f, COLOR_MUTED)
        root.addView(txtStatus, lp(8))

        // Biểu đồ
        val chartCard = card()
        chartCard.addView(label("Giá đóng cửa từng ngày", 14f, COLOR_TEXT, true))
        chartCard.addView(label("Chạm vào biểu đồ hoặc tích ô ở bảng dưới để chọn ngày", 11f, COLOR_MUTED))
        lineChart = LineChartView(this).apply { onPick = { i -> toggle(visibleStart + i) } }
        chartCard.addView(lineChart, LinearLayout.LayoutParams(-1, dpi(210)))
        chartCard.addView(label("Tăng / giảm % mỗi phiên", 14f, COLOR_TEXT, true).apply { setPadding(0, dpi(10), 0, 0) })
        barChart = BarChartView(this)
        chartCard.addView(barChart, LinearLayout.LayoutParams(-1, dpi(130)))
        root.addView(chartCard, lp())

        // Ô so sánh các ngày đã tích
        val cmp = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply { setColor(COLOR_TEXT); cornerRadius = dp(14f) }
            setPadding(dpi(16), dpi(14), dpi(16), dpi(14))
        }
        cmp.addView(label("So sánh các ngày đã tích", 13f, 0xFFC9D2E3.toInt()))
        cmpLine = label("", 15f, Color.WHITE, true)
        cmpPct = label("", 24f, Color.WHITE, true)
        cmpMoney = label("", 15f, Color.WHITE, true)
        cmp.addView(cmpLine); cmp.addView(cmpPct); cmp.addView(cmpMoney)
        val btnRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val btnAll = Button(this).apply {
            text = "Chọn tất cả"
            isAllCaps = false
            setOnClickListener {
                if (all.isNotEmpty()) {
                    selected.addAll(visibleStart until all.size)
                    refresh()
                }
            }
        }
        val clear = Button(this).apply {
            text = "Bỏ chọn tất cả"
            isAllCaps = false
            setOnClickListener { selected.clear(); refresh() }
        }
        btnRow.addView(btnAll, LinearLayout.LayoutParams(0, dpi(44), 1f).apply { rightMargin = dpi(8) })
        btnRow.addView(clear, LinearLayout.LayoutParams(0, dpi(44), 1f))
        cmp.addView(btnRow, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dpi(8) })
        root.addView(cmp, lp())

        // Tiêu đề bảng
        val head = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(Color.WHITE)
            setPadding(dpi(28), dpi(12), dpi(28), dpi(8))
        }
        head.addView(label("Chọn", 11f, COLOR_MUTED, true), LinearLayout.LayoutParams(dpi(40), -2))
        head.addView(label("Ngày", 11f, COLOR_MUTED, true), LinearLayout.LayoutParams(0, -2, 1f))
        head.addView(label("Giá đóng", 11f, COLOR_MUTED, true).apply { gravity = Gravity.END }, LinearLayout.LayoutParams(dpi(68), -2))
        head.addView(label("+/- đồng", 11f, COLOR_MUTED, true).apply { gravity = Gravity.END }, LinearLayout.LayoutParams(dpi(70), -2))
        head.addView(label("+/- %", 11f, COLOR_MUTED, true).apply { gravity = Gravity.END }, LinearLayout.LayoutParams(dpi(62), -2))
        root.addView(head, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dpi(12) })
        return root
    }

    private fun load() {
        lifecycleScope.launch {
            try {
                val bars = withContext(Dispatchers.IO) { StockApi.history(symbol, 3L * 366 + 10) }
                all = bars
                diffs = DoubleArray(bars.size) { i -> if (i == 0) 0.0 else bars[i].close - bars[i - 1].close }
                pcts = DoubleArray(bars.size) { i -> if (i == 0) 0.0 else diffs[i] / bars[i - 1].close * 100 }
                txtStatus.text = "Dữ liệu ${bars.size} phiên · từ ${bars.first().date.format(dmy)} đến ${bars.last().date.format(dmy)}"
                val last = bars.size - 1
                txtPrice.text = Fmt.money(bars[last].close) + " đ"
                val c = diffs[last]
                txtChange.setTextColor(if (c >= 0) COLOR_UP else COLOR_DOWN)
                txtChange.text = Fmt.arrow(c) + " " + Fmt.signedMoney(c) + " đ (" + Fmt.pct(pcts[last]) + ") so với phiên trước"
                refresh()
            } catch (e: Exception) {
                txtStatus.text = "Không tải được dữ liệu: ${e.message ?: "lỗi kết nối"}"
            }
        }
    }

    private fun startIndex(): Int {
        if (all.isEmpty()) return 0
        val lastDate = all.last().date
        val from: LocalDate? = when (range) {
            0 -> null
            1 -> lastDate.minusMonths(1)
            2 -> lastDate.minusMonths(6)
            3 -> lastDate.minusYears(1)
            else -> lastDate.minusYears(3)
        }
        if (from == null) return (all.size - 10).coerceAtLeast(0)
        val i = all.indexOfFirst { it.date.isAfter(from) }
        return if (i < 0) 0 else i
    }

    private fun toggle(index: Int) {
        if (index !in all.indices) return
        if (!selected.add(index)) selected.remove(index)
        refresh()
    }

    private fun refresh() {
        rangeButtons.forEachIndexed { i, b ->
            val on = i == range
            b.background = GradientDrawable().apply {
                setColor(if (on) COLOR_BLUE else Color.WHITE)
                setStroke(dpi(1), COLOR_BLUE)
                cornerRadius = dp(10f)
            }
            b.setTextColor(if (on) Color.WHITE else COLOR_BLUE)
        }
        if (all.isEmpty()) return

        visibleStart = startIndex()
        val idx = (visibleStart until all.size).toList()
        lineChart.closes = idx.map { all[it].close }
        lineChart.labels = idx.map { all[it].date.format(if (range >= 3) dmy else dm) }
        lineChart.selected = selected.filter { it >= visibleStart }.map { it - visibleStart }.toSet()
        lineChart.invalidate()
        barChart.pcts = idx.map { pcts[it] }
        barChart.selected = lineChart.selected
        barChart.invalidate()

        if (selected.size >= 2) {
            val a = selected.first()
            val b = selected.last()
            val d = all[b].close - all[a].close
            val p = d / all[a].close * 100
            val col = if (d >= 0) 0xFF7EE2A0.toInt() else 0xFFFF9A9A.toInt()
            cmpLine.text = "Từ ${all[a].date.format(dmy)} (${Fmt.money(all[a].close)}) đến ${all[b].date.format(dmy)} (${Fmt.money(all[b].close)})"
            cmpPct.text = Fmt.arrow(d) + " " + Fmt.pct(p)
            cmpPct.setTextColor(col)
            cmpMoney.text = (if (d >= 0) "Tăng " else "Giảm ") + Fmt.money(kotlin.math.abs(d)) + " đ / cổ phiếu"
            cmpMoney.setTextColor(col)
        } else {
            cmpLine.text = "Tích ít nhất 2 ngày để so sánh"
            cmpPct.text = "—"
            cmpPct.setTextColor(Color.WHITE)
            cmpMoney.text = ""
        }

        dayAdapter.items = idx.reversed().map { DayItem(it, all[it], diffs[it], pcts[it]) }
        dayAdapter.selected = selected
        dayAdapter.notifyDataSetChanged()
    }

    inner class DayAdapter(private val ctx: Context) : BaseAdapter() {
        var items: List<DayItem> = emptyList()
        var selected: Set<Int> = emptySet()

        override fun getCount() = items.size
        override fun getItem(position: Int) = items[position]
        override fun getItemId(position: Int) = items[position].index.toLong()

        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            val row = (convertView as? DayRow) ?: DayRow(ctx)
            row.bind(items[position], items[position].index in selected)
            return row
        }
    }

    inner class DayRow(ctx: Context) : LinearLayout(ctx) {
        private val check = CheckBox(ctx).apply { isClickable = false; isFocusable = false }
        private val date = label("", 13f, COLOR_TEXT)
        private val price = label("", 13f, COLOR_TEXT, true).apply { gravity = Gravity.END }
        private val diff = label("", 13f, COLOR_UP, true).apply { gravity = Gravity.END }
        private val pct = label("", 13f, COLOR_UP, true).apply { gravity = Gravity.END }

        init {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dpi(48)
            setPadding(dpi(28), 0, dpi(28), 0)
            addView(check, LayoutParams(dpi(40), -2))
            addView(date, LayoutParams(0, -2, 1f))
            addView(price, LayoutParams(dpi(68), -2))
            addView(diff, LayoutParams(dpi(70), -2))
            addView(pct, LayoutParams(dpi(62), -2))
        }

        fun bind(d: DayItem, on: Boolean) {
            check.isChecked = on
            setBackgroundColor(if (on) 0xFFFFF6DD.toInt() else Color.WHITE)
            date.text = Fmt.weekday(d.bar.date) + " " + d.bar.date.format(dmy)
            price.text = Fmt.money(d.bar.close)
            val col = if (d.diff >= 0) COLOR_UP else COLOR_DOWN
            diff.setTextColor(col)
            pct.setTextColor(col)
            if (d.index == 0) {
                diff.text = "—"
                pct.text = "—"
            } else {
                diff.text = Fmt.signedMoney(d.diff)
                pct.text = Fmt.pct(d.pct)
            }
        }
    }
}
