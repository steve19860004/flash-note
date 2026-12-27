package tw.local.flashnote

import android.accessibilityservice.AccessibilityService
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.Typeface
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.view.Display
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import android.widget.TextView
import android.widget.Toast
import kotlin.math.abs

/** 這次抓到的畫面，只放在記憶體，面板關掉就清掉 */
object Shot {
    var text = ""
    var source = ""
    var image: Bitmap? = null
    fun clear() { text = ""; source = ""; image = null }
}

/** 放「閃」按鈕；按下去才讀一次畫面文字並截一張圖。平常收到的事件全部不理。 */
class FlashService : AccessibilityService() {
    companion object {
        @Volatile var instance: FlashService? = null; private set
        const val K_FLOAT = "float"
        fun prefs(c: Context) = c.getSharedPreferences("cfg", Context.MODE_PRIVATE)!!
        fun on(c: Context): Boolean = instance != null || (Settings.Secure.getString(c.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: "")
            .split(':').any { ComponentName.unflattenFromString(it) == ComponentName(c, FlashService::class.java) }
    }

    private val main = Handler(Looper.getMainLooper())
    private val wm get() = getSystemService(WindowManager::class.java)
    private var ball: TextView? = null
    private lateinit var lp: WindowManager.LayoutParams
    private var busy = false

    override fun onServiceConnected() { instance = this; syncBall() }
    override fun onAccessibilityEvent(e: AccessibilityEvent) {}
    override fun onInterrupt() {}
    override fun onUnbind(i: Intent?): Boolean { bye(); return super.onUnbind(i) }
    override fun onDestroy() { bye(); super.onDestroy() }
    private fun bye() { hideBall(); if (instance === this) instance = null }

    fun syncBall() { if (prefs(this).getBoolean(K_FLOAT, true)) showBall() else hideBall() }
    /** 面板打開時先收起來，不要蓋住內容 */
    fun panel(open: Boolean) { ball?.visibility = if (open) View.INVISIBLE else View.VISIBLE }
    private fun hideBall() { ball?.let { b -> runCatching { wm.removeViewImmediate(b) } }; ball = null }

    @SuppressLint("ClickableViewAccessibility")
    private fun showBall() {
        if (ball != null) return
        val u = Ui(this)
        val size = u.dp(48)
        val v = TextView(this).apply {
            text = "閃"; textSize = 18f; gravity = Gravity.CENTER; setTypeface(typeface, Typeface.BOLD)
            setTextColor(Color.parseColor("#1D1500")); background = u.round(Color.parseColor("#F2B533"), 24); alpha = .88f
            contentDescription = "一鍵閃記：抓這個畫面的重點"
        }
        val scr = wm.currentWindowMetrics.bounds
        lp = WindowManager.LayoutParams(size, size, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN, PixelFormat.TRANSLUCENT).apply {
            gravity = Gravity.TOP or Gravity.START
            title = "一鍵閃記按鈕"
            fitInsetsTypes = 0   // 用整個螢幕當座標，不要被狀態列往下推
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            x = if (prefs(this@FlashService).getBoolean("left", false)) 0 else scr.width() - size
            y = (scr.height() * prefs(this@FlashService).getFloat("y", .55f)).toInt()
        }
        var sx = 0f; var sy = 0f; var ox = 0; var oy = 0; var moved = false
        val slop = u.dp(8)
        val hold = Runnable { moved = true; startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        v.setOnTouchListener { _, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { sx = e.rawX; sy = e.rawY; ox = lp.x; oy = lp.y; moved = false; main.postDelayed(hold, 600) }
                MotionEvent.ACTION_MOVE -> if (moved || abs(e.rawX - sx) > slop || abs(e.rawY - sy) > slop) {
                    moved = true; main.removeCallbacks(hold)
                    lp.x = ox + (e.rawX - sx).toInt(); lp.y = oy + (e.rawY - sy).toInt(); runCatching { wm.updateViewLayout(v, lp) }
                }
                MotionEvent.ACTION_UP -> {
                    main.removeCallbacks(hold)
                    if (!moved) capture(0) else {
                        val b = wm.currentWindowMetrics.bounds
                        val left = lp.x + size / 2 < b.width() / 2
                        lp.x = if (left) 0 else b.width() - size
                        lp.y = lp.y.coerceIn(0, b.height() - size)
                        prefs(this).edit().putBoolean("left", left).putFloat("y", lp.y.toFloat() / b.height()).apply()
                        runCatching { wm.updateViewLayout(v, lp) }
                    }
                }
                MotionEvent.ACTION_CANCEL -> main.removeCallbacks(hold)
            }
            true
        }
        runCatching { wm.addView(v, lp); ball = v }
    }

    override fun onConfigurationChanged(c: android.content.res.Configuration) { super.onConfigurationChanged(c); hideBall(); syncBall() }

    /** delay：從下拉選單按的時候，要先等選單收起來 */
    fun capture(delay: Long) {
        if (busy) return
        busy = true
        main.postDelayed({ busy = false }, 2500)
        main.postDelayed({
            Shot.clear()
            readWindow()
            ball?.visibility = View.INVISIBLE   // 截圖不要拍到按鈕
            main.postDelayed({ snap() }, 120)
        }, delay)
    }

    /** 直接讀畫面上的文字，比圖片辨識準；圖片裡的字讀不到，要靠截圖辨識 */
    private fun readWindow() {
        val root = runCatching {
            windows.firstOrNull { it.type == AccessibilityWindowInfo.TYPE_APPLICATION && it.isActive }?.root
        }.getOrNull() ?: rootInActiveWindow ?: return
        val pkg = root.packageName?.toString() ?: ""
        Shot.source = runCatching { packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString() }.getOrDefault("")
        val scr = wm.currentWindowMetrics.bounds
        val sb = StringBuilder(); val r = Rect(); var left = 4000
        fun walk(n: AccessibilityNodeInfo?) {
            if (n == null || left-- <= 0 || sb.length > 20000) return
            if (n.isVisibleToUser && !n.isPassword) {
                n.getBoundsInScreen(r)
                val s = n.text?.toString()?.takeIf { it.isNotBlank() } ?: n.contentDescription?.toString()?.takeIf { it.isNotBlank() && n.childCount == 0 }
                if (s != null && Rect.intersects(r, scr)) sb.append(s.trim()).append("\n\n")
            }
            for (i in 0 until n.childCount) walk(n.getChild(i))
        }
        runCatching { walk(root) }
        Shot.text = sb.toString().trim()
    }

    private fun snap() {
        var done = false
        fun next() { if (done) return; done = true; if (PanelActivity.front == 0) ball?.visibility = View.VISIBLE; show() }
        runCatching {
            takeScreenshot(Display.DEFAULT_DISPLAY, mainExecutor, object : TakeScreenshotCallback {
                override fun onSuccess(s: ScreenshotResult) {
                    runCatching {
                        val full = Bitmap.wrapHardwareBuffer(s.hardwareBuffer, s.colorSpace)?.copy(Bitmap.Config.ARGB_8888, false)
                        // 切掉狀態列和導覽列，不然會把手機的時鐘當成重點
                        val bar = wm.currentWindowMetrics.windowInsets.getInsetsIgnoringVisibility(android.view.WindowInsets.Type.systemBars())
                        Shot.image = full?.let { Bitmap.createBitmap(it, 0, bar.top, it.width, it.height - bar.top - bar.bottom) }
                        s.hardwareBuffer.close()
                    }
                    next()
                }
                override fun onFailure(code: Int) = next()   // 禁止截圖的 App：只用讀到的文字
            })
        }.onFailure { next() }
        main.postDelayed({ next() }, 1500)
    }

    private fun show() {
        val i = Intent(this, PanelActivity::class.java).setAction(PanelActivity.SHOT).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        PanelActivity.shownAt = 0
        runCatching { startActivity(i) }
        // 陸版系統可能擋「背景彈出介面」：沒跳出來就改用通知
        main.postDelayed({
            if (PanelActivity.shownAt != 0L) return@postDelayed
            val nm = getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(NotificationChannel("result", "抓好了", NotificationManager.IMPORTANCE_HIGH))
            nm.notify(1, Notification.Builder(this, "result").setSmallIcon(R.drawable.ic_tile).setAutoCancel(true)
                .setContentTitle("重點抓好了，點這裡看")
                .setContentText("想要直接跳出來，請允許一鍵閃記「背景彈出介面」")
                .setContentIntent(PendingIntent.getActivity(this, 2, i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)).build())
        }, 1800)
    }
}

class FlashTile : TileService() {
    override fun onStartListening() { qsTile?.apply { state = if (FlashService.on(this@FlashTile)) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE; updateTile() } }
    override fun onClick() {
        val s = FlashService.instance
        if (s == null) { Toast.makeText(this, "請先打開一鍵閃記的無障礙服務", Toast.LENGTH_LONG).show(); return }
        if (Build.VERSION.SDK_INT >= 31) s.performGlobalAction(AccessibilityService.GLOBAL_ACTION_DISMISS_NOTIFICATION_SHADE)
        else s.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
        s.capture(900)
    }
}
