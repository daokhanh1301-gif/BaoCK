package vn.vietphathome.baock

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters

class StockWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {

    companion object {
        const val KEY_SCHEDULED = "scheduled"
    }

    override suspend fun doWork(): Result {
        val ctx = applicationContext
        val scheduled = inputData.getBoolean(KEY_SCHEDULED, false)
        val tickers = Prefs.tickers(ctx)

        val quotes = mutableListOf<Quote>()
        val errors = mutableListOf<String>()
        for (t in tickers) {
            try {
                quotes += StockApi.fetch(t)
            } catch (e: Exception) {
                errors += "$t: ${e.message ?: "lỗi kết nối"}"
            }
        }

        // Mất mạng / máy chủ lỗi: thử lại tối đa 3 lần (cách 10, 20, 40 phút)
        if (tickers.isNotEmpty() && quotes.isEmpty() && runAttemptCount < 3) {
            return Result.retry()
        }

        if (tickers.isNotEmpty()) {
            Notifier.show(ctx, quotes, errors, Prefs.threshold(ctx))
        }
        if (scheduled) Scheduler.scheduleNextFromWorker(ctx)
        return Result.success()
    }
}
