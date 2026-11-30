package vn.vietphathome.baock

import android.Manifest
import android.app.TimePickerDialog
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.os.Build
import android.os.Bundle
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.text.style.RelativeSizeSpan
import android.text.style.StyleSpan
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
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.widget.doAfterTextChanged
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalTime
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

class MainActivity : AppCompatActivity() {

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
        title = "Báo biến động chứng khoán"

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
        val tv = (convertView as? TextView) ?: TextView(ctx).apply {
            val p = (12 * ctx.resources.displayMetrics.density).toInt()
            setPadding(p, p, p, p)
            textSize = 16f
        }
        val row = rows[position]
        val sb = SpannableStringBuilder()
        val start = sb.length
        sb.append(row.symbol)
        sb.setSpan(StyleSpan(Typeface.BOLD), start, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        sb.setSpan(RelativeSizeSpan(1.2f), start, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)

        val q = row.quote
        if (q == null) {
            sb.append("   ").append(row.message ?: "")
        } else {
            sb.append("   ").append(Fmt.money(q.close)).append(" đ   ")
            val cStart = sb.length
            sb.append("${Fmt.arrow(q.change)} ${Fmt.signedMoney(q.change)} (${Fmt.pct(q.pct)})")
            val color = when {
                q.change > 0 -> Color.rgb(0, 150, 60)
                q.change < 0 -> Color.rgb(210, 30, 30)
                else -> Color.rgb(200, 150, 0)
            }
            sb.setSpan(ForegroundColorSpan(color), cStart, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            sb.setSpan(StyleSpan(Typeface.BOLD), cStart, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            val dStart = sb.length
            sb.append("\nPhiên ${q.date.format(dm)} · Mở ${Fmt.money(q.open)} · Cao ${Fmt.money(q.high)}")
            sb.append(" · Thấp ${Fmt.money(q.low)} · KL ${Fmt.vol(q.volume)}")
            sb.setSpan(RelativeSizeSpan(0.8f), dStart, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        tv.text = sb
        return tv
    }
}
