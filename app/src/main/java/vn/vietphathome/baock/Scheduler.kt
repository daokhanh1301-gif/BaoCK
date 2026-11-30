package vn.vietphathome.baock

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequest
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import java.time.DayOfWeek
import java.time.Duration
import java.time.ZonedDateTime
import java.util.concurrent.TimeUnit

object Scheduler {
    private const val NAME = "bao_ck_hang_ngay"

    /** Lần báo kế tiếp: đúng giờ đã chọn, chỉ thứ 2 – thứ 6. */
    fun nextRun(ctx: Context): ZonedDateTime {
        val now = ZonedDateTime.now(VN_ZONE)
        var t = now.withHour(Prefs.hour(ctx)).withMinute(Prefs.minute(ctx))
            .withSecond(0).withNano(0)
        if (!t.isAfter(now.plusMinutes(1))) t = t.plusDays(1)
        while (t.dayOfWeek == DayOfWeek.SATURDAY || t.dayOfWeek == DayOfWeek.SUNDAY) {
            t = t.plusDays(1)
        }
        return t
    }

    private fun build(ctx: Context): OneTimeWorkRequest {
        val delay = Duration.between(ZonedDateTime.now(VN_ZONE), nextRun(ctx)).toMillis()
        return OneTimeWorkRequestBuilder<StockWorker>()
            .setInitialDelay(delay.coerceAtLeast(0), TimeUnit.MILLISECONDS)
            .setConstraints(
                Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
            )
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 10, TimeUnit.MINUTES)
            .setInputData(workDataOf(StockWorker.KEY_SCHEDULED to true))
            .build()
    }

    /** Gọi khi mở app: nếu đã có lịch thì giữ nguyên. */
    fun ensureScheduled(ctx: Context) {
        WorkManager.getInstance(ctx).enqueueUniqueWork(NAME, ExistingWorkPolicy.KEEP, build(ctx))
    }

    /** Gọi khi đổi giờ báo. */
    fun reschedule(ctx: Context) {
        WorkManager.getInstance(ctx).enqueueUniqueWork(NAME, ExistingWorkPolicy.REPLACE, build(ctx))
    }

    /** Gọi từ bên trong tác vụ đang chạy để đặt lịch ngày kế tiếp. */
    fun scheduleNextFromWorker(ctx: Context) {
        WorkManager.getInstance(ctx)
            .enqueueUniqueWork(NAME, ExistingWorkPolicy.APPEND_OR_REPLACE, build(ctx))
    }

    /** Lấy dữ liệu và báo ngay (nút "Thử báo"). */
    fun runNow(ctx: Context) {
        val req = OneTimeWorkRequestBuilder<StockWorker>()
            .setConstraints(
                Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
            )
            .build()
        WorkManager.getInstance(ctx).enqueueUniqueWork("bao_ck_thu", ExistingWorkPolicy.REPLACE, req)
    }
}
