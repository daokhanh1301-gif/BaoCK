package vn.vietphathome.baock

import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.text.NumberFormat
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToLong

val VN_ZONE: ZoneId = ZoneId.of("Asia/Ho_Chi_Minh")
private val VI = Locale("vi", "VN")
private const val BROWSER_UA =
    "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/130.0 Mobile Safari/537.36"

/** Giá từ API tính theo nghìn đồng. */
data class Quote(
    val symbol: String,
    val date: LocalDate,
    val close: Double,
    val prevClose: Double?,
    val open: Double,
    val high: Double,
    val low: Double,
    val volume: Long,
    val recent: List<Double> = emptyList(),
) {
    val change: Double get() = if (prevClose == null) 0.0 else close - prevClose
    val pct: Double get() = if (prevClose == null || prevClose == 0.0) 0.0 else change / prevClose * 100
}

/** Một phiên giao dịch. Giá tính theo nghìn đồng. */
data class Bar(
    val date: LocalDate,
    val open: Double,
    val high: Double,
    val low: Double,
    val close: Double,
    val volume: Long,
)

object StockApi {
    /** Lịch sử giá ngày từ VNDirect (miễn phí, không cần tài khoản), [days] ngày gần nhất. */
    fun history(symbol: String, days: Long): List<Bar> {
        val now = System.currentTimeMillis() / 1000
        val from = now - days * 86400
        val to = now + 86400
        val url = "https://dchart-api.vndirect.com.vn/dchart/history?resolution=D&symbol=" +
            URLEncoder.encode(symbol, "UTF-8") + "&from=$from&to=$to"
        val json = JSONObject(get(url))
        if (json.optString("s") != "ok") throw IOException("Không tìm thấy dữ liệu mã $symbol")
        val t = json.getJSONArray("t")
        val c = json.getJSONArray("c")
        val o = json.getJSONArray("o")
        val h = json.getJSONArray("h")
        val l = json.getJSONArray("l")
        val v = json.getJSONArray("v")
        val list = ArrayList<Bar>(t.length())
        for (i in 0 until t.length()) {
            list += Bar(
                date = Instant.ofEpochSecond(t.getLong(i)).atZone(VN_ZONE).toLocalDate(),
                open = o.getDouble(i),
                high = h.getDouble(i),
                low = l.getDouble(i),
                close = c.getDouble(i),
                volume = v.getLong(i),
            )
        }
        if (list.isEmpty()) throw IOException("Chưa có dữ liệu mã $symbol")
        return list
    }

    /** Giá phiên gần nhất, kèm giá 10 phiên gần đây để vẽ biểu đồ nhỏ. */
    fun fetch(symbol: String): Quote {
        val bars = history(symbol, 30)
        val last = bars.last()
        return Quote(
            symbol = symbol,
            date = last.date,
            close = last.close,
            prevClose = if (bars.size >= 2) bars[bars.size - 2].close else null,
            open = last.open,
            high = last.high,
            low = last.low,
            volume = last.volume,
            recent = bars.takeLast(10).map { it.close },
        )
    }

    // Thử lần lượt các kiểu header, vì máy chủ có thể từ chối (lỗi 406) một số kiểu
    private fun get(url: String): String {
        var lastCode = 0
        for (mode in 0..2) {
            val conn = URL(url).openConnection() as HttpURLConnection
            try {
                conn.connectTimeout = 15000
                conn.readTimeout = 20000
                when (mode) {
                    0 -> {
                        conn.setRequestProperty("User-Agent", BROWSER_UA)
                        conn.setRequestProperty("Accept", "*/*")
                        conn.setRequestProperty("Referer", "https://dchart.vndirect.com.vn/")
                        conn.setRequestProperty("Origin", "https://dchart.vndirect.com.vn")
                    }
                    1 -> {
                        conn.setRequestProperty("User-Agent", BROWSER_UA)
                        conn.setRequestProperty("Accept", "*/*")
                    }
                    else -> conn.setRequestProperty("Accept", "*/*")
                }
                lastCode = conn.responseCode
                if (lastCode == 200) {
                    return conn.inputStream.bufferedReader().use { it.readText() }
                }
            } finally {
                conn.disconnect()
            }
        }
        throw IOException("Máy chủ trả lỗi $lastCode")
    }
}

object Fmt {
    private val intFmt: NumberFormat get() = NumberFormat.getIntegerInstance(VI)

    /** Nghìn đồng -> "84.240" (đồng). */
    fun money(kVnd: Double): String = intFmt.format((kVnd * 1000).roundToLong())

    fun signedMoney(kVnd: Double): String =
        (if (kVnd > 0) "+" else if (kVnd < 0) "-" else "") + money(abs(kVnd))

    fun pct(p: Double): String = String.format(VI, "%+.2f%%", p)

    fun vol(v: Long): String = intFmt.format(v)

    fun arrow(change: Double): String = when {
        change > 0 -> "▲"
        change < 0 -> "▼"
        else -> "■"
    }

    fun weekday(d: LocalDate): String = when (d.dayOfWeek.value) {
        7 -> "CN"
        else -> "T" + (d.dayOfWeek.value + 1)
    }

    fun line(q: Quote): String =
        "${q.symbol}: ${money(q.close)} ${arrow(q.change)} ${signedMoney(q.change)} (${pct(q.pct)})"
}
