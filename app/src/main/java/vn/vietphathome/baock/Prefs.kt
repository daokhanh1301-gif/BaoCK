package vn.vietphathome.baock

import android.content.Context

object Prefs {
    private const val FILE = "bao_ck"

    private fun sp(ctx: Context) = ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun tickers(ctx: Context): List<String> =
        (sp(ctx).getString("tickers", "FPT") ?: "")
            .split(",").map { it.trim() }.filter { it.isNotEmpty() }

    fun setTickers(ctx: Context, list: List<String>) =
        sp(ctx).edit().putString("tickers", list.joinToString(",")).apply()

    fun threshold(ctx: Context): Float = sp(ctx).getFloat("threshold", 3f)
    fun setThreshold(ctx: Context, v: Float) = sp(ctx).edit().putFloat("threshold", v).apply()

    fun zoom(ctx: Context): Float = sp(ctx).getFloat("zoom", 1f)
    fun setZoom(ctx: Context, v: Float) = sp(ctx).edit().putFloat("zoom", v).commit()

    fun hour(ctx: Context): Int = sp(ctx).getInt("hour", 15)
    fun minute(ctx: Context): Int = sp(ctx).getInt("minute", 15)
    fun setTime(ctx: Context, h: Int, m: Int) =
        sp(ctx).edit().putInt("hour", h).putInt("minute", m).apply()
}
