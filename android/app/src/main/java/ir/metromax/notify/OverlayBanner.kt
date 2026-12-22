package ir.metromax.notify

import android.content.Context
import android.graphics.Color
import android.graphics.Outline
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewOutlineProvider
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import ir.metromax.data.settings.AppLocale
import ir.metromax.util.Permissions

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

    /**
     * [colors]: the station's lines, the border split between them (an interchange shows each); [badge]: a short word
     * at the title's far end, on the left (owner, Dec 2026: "BRT" at a bus stop).
     */
    fun show(
        title: String, subtitle: String?, colors: List<Int>, durationMs: Long = DEFAULT_DURATION_MS,
        titleSp: Float = DEFAULT_TITLE_SP, badge: String? = null,
    ) {
        if (!Permissions.canDrawOverlays(context)) return
        handler.post {
            dismiss()
            val view = previewView(title, subtitle, colors, titleSp, badge)
            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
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

    /** Builds the actual station banner for embedding in an in-app preview. */
    fun previewView(
        title: String, subtitle: String?, colors: List<Int> = emptyList(),
        titleSp: Float = DEFAULT_TITLE_SP, badge: String? = null
    ): View =
        buildView(title, subtitle, colors.ifEmpty { listOf(DEFAULT_COLOR) }, titleSp, badge)

    private fun buildView(
        title: String,
        subtitle: String?,
        colors: List<Int>,
        titleSp: Float,
        badge: String?
    ): View {
        val card = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection =
                if (AppLocale.current.rtl) View.LAYOUT_DIRECTION_RTL else View.LAYOUT_DIRECTION_LTR
            setPadding(dp(20), dp(14), dp(20), dp(14))
            background =
                SplitBorderDrawable(colors, 0xF0202124.toInt(), dp(3).toFloat(), dp(20).toFloat())
            // The shadow follows the rounded card (a plain rectangle showed at its corners).
            outlineProvider = object : ViewOutlineProvider() {
                override fun getOutline(view: View, outline: Outline) =
                    outline.setRoundRect(0, 0, view.width, view.height, dp(20).toFloat())
            }
            clipToOutline = true
            elevation = dp(8).toFloat()
        }
        // The title, and the badge at its far end (the left, right to left).
        val titleRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection =
                if (AppLocale.current.rtl) View.LAYOUT_DIRECTION_RTL else View.LAYOUT_DIRECTION_LTR
            gravity = Gravity.CENTER_VERTICAL
        }
        titleRow.addView(TextView(context).apply {
            text = title
            setTextColor(0xFFFFFFFF.toInt())
            setTextSize(TypedValue.COMPLEX_UNIT_SP, titleSp)
            typeface = Typeface.DEFAULT_BOLD
        }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        if (badge != null) titleRow.addView(
            TextView(context).apply {
                text = badge
                // Dark on a light line colour, white on a dark one (the rule of the app's line badges).
                setTextColor(if (Color.luminance(colors.first()) > 0.5f) 0xFF1B1B1B.toInt() else 0xFFFFFFFF.toInt())
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
                typeface = Typeface.DEFAULT_BOLD
                setPadding(dp(10), dp(4), dp(10), dp(4))
                background = GradientDrawable().apply {
                    cornerRadius = dp(8).toFloat(); setColor(colors.first())
                }
            },
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { marginStart = dp(12) })
        card.addView(titleRow)
        if (!subtitle.isNullOrBlank()) {
            card.addView(TextView(context).apply {
                text = subtitle
                setTextColor(0xFFDDDDDD.toInt())
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            })
        }
        return LinearLayout(context).apply {
            setPadding(dp(16), 0, dp(16), 0)
            addView(
                card,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
            )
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
