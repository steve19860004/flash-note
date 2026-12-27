package tw.local.flashnote

import android.content.Context
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.content.res.ColorStateList
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.widget.LinearLayout
import android.widget.TextView

/** 畫面小工具：深藍＋黃，跟著系統深色模式 */
class Ui(val c: Context) {
    val dark = (c.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
    private fun pick(l: String, d: String) = Color.parseColor(if (dark) d else l)
    val page = pick("#EEF2F5", "#0F171E")
    val card = pick("#FFFFFF", "#1A252F")
    val field = pick("#F2F5F8", "#23313D")
    val ink = pick("#14212D", "#EAF0F5")
    val sub = pick("#5A6A78", "#9FB0BE")
    val navy = pick("#17324D", "#F2B533")
    val onNavy = pick("#FFFFFF", "#1D1500")
    val amber = Color.parseColor("#F2A900")
    val warn = pick("#8A5A00", "#F2C14E")
    val ok = pick("#1F7A4D", "#5CC98F")

    fun dp(v: Int) = (v * c.resources.displayMetrics.density + .5f).toInt()
    fun round(color: Int, r: Int = 14) = GradientDrawable().apply { setColor(color); cornerRadius = dp(r).toFloat() }
    fun col() = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL }
    fun row() = LinearLayout(c).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }

    fun text(s: CharSequence, size: Float = 14.5f, color: Int = ink, bold: Boolean = false) = TextView(c).apply {
        text = s; textSize = size; setTextColor(color); setLineSpacing(0f, 1.15f)
        if (bold) setTypeface(typeface, Typeface.BOLD)
    }

    fun btn(s: String, primary: Boolean = false, size: Float = 14.5f, click: () -> Unit) = TextView(c).apply {
        text = s; textSize = size; gravity = Gravity.CENTER
        setTextColor(if (primary) onNavy else ink)
        if (primary) setTypeface(typeface, Typeface.BOLD)
        background = RippleDrawable(ColorStateList.valueOf(0x33888888), round(if (primary) navy else field, 10), null)
        setPadding(dp(14), dp(11), dp(14), dp(11)); minHeight = dp(44)
        isClickable = true; isFocusable = true
        setOnClickListener { click() }
    }

    fun lp(w: Int = -1, h: Int = -2, top: Int = 0, weight: Float = 0f, end: Int = 0) =
        LinearLayout.LayoutParams(w, h, weight).apply { topMargin = dp(top); marginEnd = dp(end) }

    fun box(pad: Int = 16) = col().apply { background = round(card); setPadding(dp(pad), dp(pad - 2), dp(pad), dp(pad - 2)) }

    /** 一排按鈕，放不下自動換行 */
    fun flow(vararg v: View): ViewGroup = Flow(c, dp(8)).apply { v.forEach { addView(it) } }

    /** Android 15 之後畫面會延伸到狀態列和鍵盤底下，自己留空間 */
    fun insets(v: View, top: Boolean = true) = v.setOnApplyWindowInsetsListener { x, i ->
        val b = i.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.ime() or WindowInsets.Type.displayCutout())
        x.setPadding(b.left, if (top) b.top else 0, b.right, b.bottom)
        WindowInsets.CONSUMED
    }
}

class Flow(c: Context, private val gap: Int) : ViewGroup(c) {
    private fun place(w: Int, put: Boolean): Int {
        var x = 0; var y = 0; var rowH = 0
        for (i in 0 until childCount) {
            val v = getChildAt(i)
            if (x > 0 && x + v.measuredWidth > w) { x = 0; y += rowH + gap; rowH = 0 }
            if (put) v.layout(x, y, x + v.measuredWidth, y + v.measuredHeight)
            x += v.measuredWidth + gap; rowH = maxOf(rowH, v.measuredHeight)
        }
        return y + rowH
    }
    override fun onMeasure(ws: Int, hs: Int) {
        val w = MeasureSpec.getSize(ws)
        for (i in 0 until childCount) getChildAt(i).measure(MeasureSpec.makeMeasureSpec(w, MeasureSpec.AT_MOST), MeasureSpec.UNSPECIFIED)
        setMeasuredDimension(w, place(w, false))
    }
    override fun onLayout(ch: Boolean, l: Int, t: Int, r: Int, b: Int) { place(r - l, true) }
}
