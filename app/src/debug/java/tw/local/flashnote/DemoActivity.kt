package tw.local.flashnote

import android.app.Activity
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout

/** 測試用的假聊天畫面（只在 debug 版）。image=true 時改成一張圖，文字讀不到，只能靠截圖辨識。內容都是編的。 */
class DemoActivity : Activity() {
    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        val u = Ui(this)
        val root = u.col().apply { setBackgroundColor(Color.parseColor("#DCE7EF")); setPadding(u.dp(14), u.dp(60), u.dp(14), 0) }
        if (intent.getBooleanExtra("image", false)) root.addView(object : View(this) {
            init { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }
            override fun onDraw(c: Canvas) {
                c.drawColor(Color.WHITE)
                val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK; textSize = u.dp(20).toFloat() }
                listOf("到店取貨通知", "取件碼：7K29-4418", "取貨期限 2027/01/08 23:59", "門市：台中市西屯區福科路88號", "電話 04-2345-6789")
                    .forEachIndexed { i, s -> c.drawText(s, u.dp(16).toFloat(), u.dp(50 + i * 44).toFloat(), p) }
            }
        }, LinearLayout.LayoutParams(-1, u.dp(280)))
        else {
            root.addView(u.text("王先生（示範）", 18f, Color.parseColor("#14212D"), true))
            fun say(s: String, t: String, mine: Boolean = false) {
                val r = u.row().apply { gravity = (if (mine) Gravity.END else Gravity.START) or Gravity.BOTTOM }
                val m = u.text(s, 16f, Color.parseColor("#14212D")).apply {
                    background = u.round(if (mine) Color.parseColor("#BFE8B5") else Color.WHITE, 16); setPadding(u.dp(14), u.dp(10), u.dp(14), u.dp(10)); maxWidth = u.dp(260)
                }
                val time = u.text(t, 11f, Color.parseColor("#5A6A78")).apply { setPadding(u.dp(6), 0, u.dp(6), 0) }
                if (mine) { r.addView(time); r.addView(m) } else { r.addView(m); r.addView(time) }
                root.addView(r, u.lp(top = 12))
            }
            say("師傅你好，客廳冷氣不冷，可以來看看嗎？", "下午 2:15")
            say("可以，請給我地址和電話", "已讀\n下午 2:18", true)
            say("台中市西屯區文心路三段100號5樓", "下午 2:20")
            say("0912-345-678 王先生", "下午 2:20")
            say("週三下午兩點方便嗎？", "下午 2:21")
        }
        setContentView(root)
    }
}
