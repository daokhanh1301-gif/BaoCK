package vn.vietphathome.baock

import android.Manifest
import android.app.TimePickerDialog
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.os.Build
import android.os.Bundle
import android.content.Intent
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.widget.LinearLayout
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.ListView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import android.view.Menu
import android.view.MenuItem
import androidx.core.content.ContextCompat
import androidx.core.widget.doAfterTextChanged
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalTime
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

class MainActivity : BaseActivity() {

    private lateinit var adapter: QuoteAdapter
    private lateinit var txtStatus: TextView
    private lateinit var txtUpdated: TextView

    private val askNotif =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
            if (!ok) toast("Bạn cần cho phép thông báo thì app mới báo được")
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        title = "Báo biến động CK"

        val input = findViewById<EditText>(R.id.inputTicker)
        val list = findViewById<ListView>(R.id.list)
        val inputThreshold = findViewById<EditText>(R.id.inputThreshold)
        txtStatus = findViewById(R.id.txtStatus)
        txtUpdated = findViewById(R.id.txtUpdated)

        adapter = QuoteAdapter(this)
        list.adapter = adapter

        findViewById<Button>(R.id.btnAdd).setOnClickListener {
            val s = input.text.toString().trim().uppercase()
            val cur = Prefs.tickers(this)
            when {
                !Regex("^[A-Z0-9]{2,10}$").matches(s) -> toast("Mã không hợp lệ")
                s in cur -> toast("$s đã có trong danh sách")
                else -> {
                    Prefs.setTickers(this, cur + s)
                    input.setText("")
                    reload()
                }
            }
        }

        list.setOnItemClickListener { _, _, pos, _ ->
            startActivity(Intent(this, DetailActivity::class.java).putExtra("symbol", adapter.getItem(pos).symbol))
        }

        list.setOnItemLongClickListener { _, _, pos, _ ->
            val sym = adapter.getItem(pos).symbol
            AlertDialog.Builder(this)
                .setMessage("Xoá mã $sym khỏi danh sách theo dõi?")
                .setPositiveButton("Xoá") { _, _ ->
                    Prefs.setTickers(this, Prefs.tickers(this) - sym)
                    reload()
                }
                .setNegativeButton("Huỷ", null)
                .show()
            true
        }

        inputThreshold.setText(formatThreshold(Prefs.threshold(this)))
        inputThreshold.doAfterTextChanged { e ->
            e?.toString()?.replace(',', '.')?.toFloatOrNull()?.let {
                if (it > 0) Prefs.setThreshold(this, it)
            }
        }

        findViewById<Button>(R.id.btnTime).setOnClickListener {
            TimePickerDialog(this, { _, h, m ->
                Prefs.setTime(this, h, m)
                Scheduler.reschedule(this)
                updateStatus()
            }, Prefs.hour(this), Prefs.minute(this), true).show()
        }

        findViewById<Button>(R.id.btnRefresh).setOnClickListener { reload() }

        findViewById<Button>(R.id.btnTest).setOnClickListener {
            Scheduler.runNow(this)
            toast("Đang lấy giá, thông báo sẽ hiện sau vài giây")
        }

        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED
        ) {
            askNotif.launch(Manifest.permission.POST_NOTIFICATIONS)
        }

        Scheduler.ensureScheduled(this)
        updateStatus()
        reload()
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menu.add(0, 1, 0, "−  Thu nhỏ").setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS or MenuItem.SHOW_AS_ACTION_WITH_TEXT).setTitle("A−")
        menu.add(0, 2, 1, "+  Phóng to").setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS or MenuItem.SHOW_AS_ACTION_WITH_TEXT).setTitle("A+")
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        when (item.itemId) {
            1 -> zoomBy(-0.1f)
            2 -> zoomBy(0.1f)
            else -> return super.onOptionsItemSelected(item)
        }
        return true
    }

    private fun formatThreshold(v: Float): String =
        if (v % 1f == 0f) v.toInt().toString() else v.toString()

    private fun updateStatus() {
        val time = LocalTime.of(Prefs.hour(this), Prefs.minute(this))
            .format(DateTimeFormatter.ofPattern("HH:mm"))
        val next = Scheduler.nextRun(this)
            .format(DateTimeFormatter.ofPattern("HH:mm 'ngày' dd/MM"))
        txtStatus.text = "Báo hằng ngày lúc $time (thứ 2 – thứ 6) · lần tới: $next"
    }

    private fun reload() {
        val tickers = Prefs.tickers(this)
        adapter.setRows(tickers.map { Row(it, null, "Đang tải…") })
        txtUpdated.text = if (tickers.isEmpty()) "Chưa có mã nào — nhập mã ở trên để theo dõi" else ""
        lifecycleScope.launch {
            val rows = withContext(Dispatchers.IO) {
                tickers.map { t ->
                    try {
                        Row(t, StockApi.fetch(t), null)
                    } catch (e: Exception) {
                        Row(t, null, e.message ?: "Lỗi kết nối")
                    }
                }
            }
            adapter.setRows(rows)
            if (tickers.isNotEmpty()) {
                txtUpdated.text = "Cập nhật lúc " + ZonedDateTime.now(VN_ZONE)
                    .format(DateTimeFormatter.ofPattern("HH:mm:ss dd/MM"))
            }
        }
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()
}

data class Row(val symbol: String, val quote: Quote?, val message: String?)

class QuoteAdapter(private val ctx: Context) : BaseAdapter() {
    private var rows: List<Row> = emptyList()
    private val dm = DateTimeFormatter.ofPattern("dd/MM")

    fun setRows(r: List<Row>) {
        rows = r
        notifyDataSetChanged()
    }

    override fun getCount() = rows.size
    override fun getItem(position: Int) = rows[position]
    override fun getItemId(position: Int) = position.toLong()

    override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
        val v = (convertView as? RowView) ?: RowView(ctx)
        v.bind(rows[position], dm)
        return v
    }
}

/** Một dòng trong danh sách: mã · biểu đồ nhỏ · giá, %, tiền tăng/giảm. */
class RowView(ctx: Context) : LinearLayout(ctx) {
    private val sym = TextView(ctx)
    private val sub = TextView(ctx)
    private val spark = SparkView(ctx)
    private val price = TextView(ctx)
    private val badge = TextView(ctx)
    private val diff = TextView(ctx)

    init {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        val p = ctx.dpi(14)
        setPadding(ctx.dpi(16), p, ctx.dpi(16), p)
        background = GradientDrawable().apply { setColor(Color.WHITE); cornerRadius = ctx.dp(14f) }

        val leftCol = LinearLayout(ctx).apply { orientation = VERTICAL }
        sym.setTextColor(COLOR_TEXT); sym.textSize = 18f; sym.setTypeface(null, Typeface.BOLD)
        sub.setTextColor(COLOR_MUTED); sub.textSize = 11f
        leftCol.addView(sym); leftCol.addView(sub)
        addView(leftCol, LayoutParams(ctx.dpi(86), LayoutParams.WRAP_CONTENT))

        addView(spark, LayoutParams(ctx.dpi(80), ctx.dpi(36)))

        val rightCol = LinearLayout(ctx).apply { orientation = VERTICAL; gravity = Gravity.END }
        price.setTextColor(COLOR_TEXT); price.textSize = 16f; price.setTypeface(null, Typeface.BOLD)
        badge.setTextColor(Color.WHITE); badge.textSize = 13f; badge.setTypeface(null, Typeface.BOLD)
        badge.setPadding(ctx.dpi(8), ctx.dpi(2), ctx.dpi(8), ctx.dpi(2))
        diff.textSize = 12f; diff.setTypeface(null, Typeface.BOLD)
        rightCol.addView(price); rightCol.addView(badge); rightCol.addView(diff)
        addView(rightCol, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
    }

    fun bind(row: Row, dm: DateTimeFormatter) {
        sym.text = row.symbol
        val q = row.quote
        if (q == null) {
            sub.text = row.message ?: ""
            spark.set(emptyList(), COLOR_BLUE)
            price.text = ""
            badge.visibility = GONE
            diff.text = ""
            return
        }
        val color = if (q.change >= 0) COLOR_UP else COLOR_DOWN
        sub.text = "Phiên " + q.date.format(dm)
        spark.set(q.recent, color)
        price.text = Fmt.money(q.close) + " đ"
        badge.visibility = VISIBLE
        badge.text = Fmt.arrow(q.change) + " " + Fmt.pct(q.pct)
        badge.background = GradientDrawable().apply { setColor(color); cornerRadius = context.dp(8f) }
        diff.setTextColor(color)
        diff.text = Fmt.signedMoney(q.change) + " đ"
    }
}
