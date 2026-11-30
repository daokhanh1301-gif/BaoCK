package vn.vietphathome.baock

import android.content.Context
import android.content.res.Configuration
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import kotlin.math.roundToInt

/**
 * Màn hình có thể phóng to / thu nhỏ toàn bộ (chữ, nút, biểu đồ).
 * Chụm hoặc mở 2 ngón tay, hoặc gọi [zoomBy] từ nút + / −.
 */
open class BaseActivity : AppCompatActivity() {

    override fun attachBaseContext(newBase: Context) {
        val zoom = Prefs.zoom(newBase)
        if (zoom == 1f) {
            super.attachBaseContext(newBase)
            return
        }
        val cfg = Configuration(newBase.resources.configuration)
        cfg.densityDpi = (cfg.densityDpi * zoom).roundToInt()
        super.attachBaseContext(newBase.createConfigurationContext(cfg))
    }

    private var pinch = 1f
    private val scaleDetector by lazy {
        ScaleGestureDetector(this, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScaleBegin(detector: ScaleGestureDetector): Boolean {
                pinch = 1f
                return true
            }

            override fun onScale(detector: ScaleGestureDetector): Boolean {
                pinch *= detector.scaleFactor
                return true
            }

            override fun onScaleEnd(detector: ScaleGestureDetector) {
                if (pinch > 1.12f) zoomBy(0.1f) else if (pinch < 0.88f) zoomBy(-0.1f)
            }
        })
    }

    private var cancelled = false

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        scaleDetector.onTouchEvent(ev)
        if (ev.actionMasked == MotionEvent.ACTION_DOWN) cancelled = false
        if (ev.pointerCount > 1 && !cancelled) {
            // Đang chụm 2 ngón: huỷ thao tác chạm để không bấm nhầm nút
            val c = MotionEvent.obtain(ev)
            c.action = MotionEvent.ACTION_CANCEL
            super.dispatchTouchEvent(c)
            c.recycle()
            cancelled = true
        }
        if (cancelled) return true
        return super.dispatchTouchEvent(ev)
    }

    fun zoomBy(delta: Float) {
        val old = Prefs.zoom(this)
        val z = ((old + delta) * 10).roundToInt() / 10f
        val clamped = z.coerceIn(0.7f, 1.6f)
        if (clamped == old) {
            Toast.makeText(this, if (delta > 0) "Đã to nhất" else "Đã nhỏ nhất", Toast.LENGTH_SHORT).show()
            return
        }
        Prefs.setZoom(this, clamped)
        Toast.makeText(this, "Cỡ hiển thị ${(clamped * 100).roundToInt()}%", Toast.LENGTH_SHORT).show()
        recreate()
    }
}
