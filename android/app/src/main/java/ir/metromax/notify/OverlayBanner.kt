package ir.metromax.notify

import android.os.Build
import android.content.Context
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import ir.metromax.util.Permissions
import androidx.core.content.ContextCompat

/**
 * A short-lived banner drawn over other apps when a station is reached, so the station
 * name is visible even while the user is in another app. Needs "display over other apps".
 * Plain Views on purpose: a service has no Compose lifecycle owner.
 */
class OverlayBanner(private val context: Context) {
    private val windowManager = ContextCompat.getSystemService(context, WindowManager::class.java)
    private val handler = Handler(Looper.getMainLooper())
    private var current: View? = null
    private val hide = Runnable { dismiss() }

    fun show(title: String, subtitle: String?, color: Int?, durationMs: Long = DEFAULT_DURATION_MS, titleSp: Float = DEFAULT_TITLE_SP) {
        if (!Permissions.canDrawOverlays(context)) return
        handler.post {
            dismiss()
            val view = buildView(title, subtitle, color ?: DEFAULT_COLOR, titleSp)
            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                // The overlay window type of Android 8+; before it, the phone-call type that over-app banners used.
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                else @Suppress("DEPRECATION") WindowManager.LayoutParams.TYPE_PHONE,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT,
            ).apply {
                gravity = Gravity.TOP
                y = dp(48)
            }
            view.setOnClickListener { dismiss() }
            try {
                windowManager?.addView(view, params)
                current = view
                handler.postDelayed(hide, durationMs)
            } catch (_: RuntimeException) {
                current = null
            }
        }
    }

    fun dismiss() {
        handler.removeCallbacks(hide)
        current?.let { runCatching { windowManager?.removeView(it) } }
        current = null
    }

    private fun buildView(title: String, subtitle: String?, color: Int, titleSp: Float): View {
        val card = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setPadding(dp(20), dp(14), dp(20), dp(14))
            background = GradientDrawable().apply {
                cornerRadius = dp(20).toFloat()
                setColor(0xF0202124.toInt())
                setStroke(dp(3), color)
            }
            elevation = dp(8).toFloat()
        }
        card.addView(TextView(context).apply {
            text = title
            setTextColor(0xFFFFFFFF.toInt())
            setTextSize(TypedValue.COMPLEX_UNIT_SP, titleSp)
            typeface = Typeface.DEFAULT_BOLD
        })
        if (!subtitle.isNullOrBlank()) {
            card.addView(TextView(context).apply {
                text = subtitle
                setTextColor(0xFFDDDDDD.toInt())
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            })
        }
        return LinearLayout(context).apply {
            setPadding(dp(16), 0, dp(16), 0)
            addView(card, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        }
    }

    private fun dp(v: Int) = (v * context.resources.displayMetrics.density).toInt()

    private companion object {
        const val DEFAULT_DURATION_MS = 7_000L
        const val DEFAULT_TITLE_SP = 22f
        const val ARRIVAL_TITLE_SP = 34f
        const val DEFAULT_COLOR = 0xFF1E88E5.toInt()
    }
}
