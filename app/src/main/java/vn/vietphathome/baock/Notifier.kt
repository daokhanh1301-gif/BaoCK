package vn.vietphathome.baock

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlin.math.abs

object Notifier {
    private const val CHANNEL = "bien_dong_ck"
    private val DM = DateTimeFormatter.ofPattern("dd/MM")

    private fun ensureChannel(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(CHANNEL) == null) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL, "Biến động chứng khoán", NotificationManager.IMPORTANCE_HIGH)
                    .apply { description = "Báo giá cuối phiên các mã đang theo dõi" }
            )
        }
    }

    @SuppressLint("MissingPermission")
    fun show(ctx: Context, quotes: List<Quote>, errors: List<String>, threshold: Float) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED
        ) return
        ensureChannel(ctx)

        val today = LocalDate.now(VN_ZONE)
        val strong = quotes.filter { abs(it.pct) >= threshold }

        var title = when {
            quotes.size == 1 -> {
                val q = quotes[0]
                "${q.symbol} ${Fmt.money(q.close)} ${Fmt.arrow(q.change)} ${Fmt.pct(q.pct)}"
            }
            quotes.isEmpty() -> "Không lấy được giá chứng khoán"
            else -> "Biến động CK ${today.format(DM)} · ${quotes.size} mã"
        }
        if (strong.isNotEmpty()) title = "⚠️ $title"

        val lines = mutableListOf<String>()
        // Mã biến động mạnh xếp lên đầu
        quotes.sortedByDescending { abs(it.pct) }.forEach { q ->
            val mark = if (abs(q.pct) >= threshold) "⚠️ " else ""
            lines += mark + Fmt.line(q) + " · KL ${Fmt.vol(q.volume)}"
        }
        val oldDates = quotes.map { it.date }.filter { it != today }.distinct()
        if (oldDates.isNotEmpty()) {
            lines += "Hôm nay chưa có phiên mới — đang hiện phiên ${oldDates.max().format(DM)}"
        }
        errors.forEach { lines += "❌ $it" }

        val pi = PendingIntent.getActivity(
            ctx, 0, Intent(ctx, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val n = NotificationCompat.Builder(ctx, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat)
            .setContentTitle(title)
            .setContentText(lines.firstOrNull() ?: "")
            .setStyle(NotificationCompat.BigTextStyle().bigText(lines.joinToString("\n")))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(pi)
            .setAutoCancel(true)
            .build()

        NotificationManagerCompat.from(ctx).notify(1001, n)
    }
}
