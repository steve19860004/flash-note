package tw.local.flashnote

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.app.NotificationManager
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.Toast
import tw.local.blackbox.BlackBox
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : Activity() {
    private lateinit var ui: Ui
    private lateinit var setup: LinearLayout
    private lateinit var list: LinearLayout
    private var query = ""
    private var showDone = false

    private val brand = (Build.MANUFACTURER + " " + Build.BRAND).lowercase()
    private val xiaomi get() = listOf("xiaomi", "redmi", "poco").any { it in brand }
    private val vivo get() = listOf("vivo", "iqoo").any { it in brand }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        actionBar?.hide()
        ui = Ui(this)
        val root = ui.col().apply { setBackgroundColor(ui.page) }
        ui.insets(root)
        val sc = ScrollView(this)
        val body = ui.col().apply { setPadding(ui.dp(16), ui.dp(14), ui.dp(16), ui.dp(40)) }
        sc.addView(body); root.addView(sc, LinearLayout.LayoutParams(-1, -1)); setContentView(root)
        if (!ui.dark) window.insetsController?.setSystemBarsAppearance(24, 24)   // 淺色背景時，狀態列和導覽列用深色圖示
        with(ui) {
            body.addView(text("一鍵閃記", 26f, bold = true))
            body.addView(text("按一下，把畫面上的時間、地址、電話、取件碼記下來。", 14f, sub), lp(top = 2))
            setup = col(); body.addView(setup, lp(top = 12))
            body.addView(btn("貼上文字來抓重點") { paste() }, lp(top = 10))
            body.addView(EditText(c).apply {
                hint = "搜尋：電話、地址、名字…"; textSize = 15f; setTextColor(ink); setHintTextColor(sub); isSingleLine = true
                background = round(card, 10); setPadding(dp(14), dp(12), dp(14), dp(12))
                addTextChangedListener(object : TextWatcher {
                    override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                    override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                    override fun afterTextChanged(s: Editable?) { query = s.toString().trim(); notes() }
                })
            }, lp(top = 10))
            list = col(); body.addView(list, lp(top = 4))
            val s = box()
            s.addView(text("☕ 支持開發・回報問題", 16f, bold = true))
            s.addView(text("本 App 永久免費、不鎖功能。大部分改進來自網友回報；覺得好用的話，歡迎請開發者喝杯咖啡，讓工具繼續更新。", 13f, sub), lp(top = 4))
            s.addView(flow(
                btn("☕ 支持開發（贊助）", true, 13.5f) { url("https://steve19860004.github.io/timeline-macrodroid-guide/support.html?app=flashnote") },
                btn("🐞 回報 bug", size = 13.5f) { url("https://github.com/steve19860004/flash-note/issues/new?template=bug.yml") },
                btn("💡 提功能建議", size = 13.5f) { url("https://github.com/steve19860004/flash-note/issues/new?template=feature.yml") },
                btn("📖 使用教學", size = 13.5f) { url("https://steve19860004.github.io/timeline-macrodroid-guide/flashnote.html") },
                btn("🛟 黑盒子・自動恢復", size = 13.5f) { BlackBox.open(this@MainActivity) }
            ), lp(top = 10))
            val v = runCatching { packageManager.getPackageInfo(packageName, 0).versionName }.getOrNull()
            s.addView(text("一鍵閃記 v$v・GPLv3 開源・沒有網路權限，資料只在這支手機。移除 App 會一起刪掉。", 12.5f, sub), lp(top = 10))
            body.addView(s, lp(top = 18))
        }
    }

    override fun onResume() { super.onResume(); setupCard(); notes() }

    private fun setupCard(): Unit = with(ui) {
        setup.removeAllViews()
        val on = FlashService.on(c)
        val nOk = getSystemService(NotificationManager::class.java).areNotificationsEnabled()
        val b = box()
        b.addView(text(if (on) "✓ 可以用了" else "第一次使用，先打開這個", 16f, if (on) ok else ink, true))
        if (!on) {
            b.addView(text("無障礙服務：讓「閃」按鈕出現，按下去才讀一次畫面文字。\n如果顯示「受限制的設定」：先到應用程式資訊，點右上角 ⋮ →「允許受限制的設定」，再回來打開。", 13.5f, sub), lp(top = 4))
            b.addView(flow(btn("打開無障礙服務", true) { go(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }, btn("應用程式資訊") { details() }), lp(top = 10))
        } else {
            b.addView(Switch(c).apply {
                text = "顯示「閃」懸浮按鈕"; textSize = 15f; setTextColor(ink); setPadding(0, dp(8), 0, dp(4))
                isChecked = FlashService.prefs(c).getBoolean(FlashService.K_FLOAT, true)
                setOnCheckedChangeListener { _, v -> FlashService.prefs(c).edit().putBoolean(FlashService.K_FLOAT, v).apply(); FlashService.instance?.syncBall() }
            }, lp())
            b.addView(text("按一下抓重點，拖動可以換位置，長按回到這裡。不想看到按鈕，可以改用下拉選單的「一鍵閃記」磁貼。", 13f, sub))
        }
        if (!nOk) b.addView(btn("允許通知（釘選取件碼用）") {
            if (Build.VERSION.SDK_INT >= 33) requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
            else go(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName))
        }, lp(top = 10))
        if (on && (xiaomi || vivo)) {
            b.addView(text("按了「閃」卻只跳通知？到權限頁允許「" + (if (xiaomi) "後台彈出界面" else "後台彈出介面") + "」。", 13f, warn), lp(top = 8))
            b.addView(btn("打開權限頁") {
                val i = if (xiaomi) Intent("miui.intent.action.APP_PERM_EDITOR").putExtra("extra_pkgname", packageName)
                else Intent().setComponent(ComponentName("com.vivo.permissionmanager", "com.vivo.permissionmanager.activity.SoftPermissionDetailActivity")).putExtra("packagename", packageName)
                if (runCatching { startActivity(i) }.isFailure) details()
            }, lp(top = 8))
        }
        setup.addView(b)
    }

    override fun onRequestPermissionsResult(r: Int, p: Array<out String>, g: IntArray) { super.onRequestPermissionsResult(r, p, g); setupCard() }

    private fun notes(): Unit = with(ui) {
        list.removeAllViews()
        val all = Store.all(c)
        val hit = all.filter { it.matches(query) }
        val doing = hit.filter { !it.done }; val done = hit.filter { it.done }
        if (all.isEmpty()) list.addView(text("還沒有紀錄。\n在 LINE 或任何 App 按一下「閃」試試看，也可以選取文字，在選單裡找「一鍵閃記」。", 14f, sub), lp(top = 16))
        else if (hit.isEmpty()) list.addView(text("找不到「$query」", 14f, sub), lp(top = 16))
        doing.forEach { list.addView(card(it), lp(top = 10)) }
        if (done.isNotEmpty()) {
            list.addView(btn(if (showDone || query.isNotBlank()) "已完成（${done.size}）" else "看已完成的（${done.size}）") { showDone = !showDone; notes() }, lp(top = 14))
            if (showDone || query.isNotBlank()) done.forEach { list.addView(card(it), lp(top = 10)) }
        }
    }

    private fun card(n: Note): View = with(ui) {
        val b = box()
        if (n.done) b.alpha = .6f
        b.addView(text(n.heading(), 16.5f, bold = true))
        b.addView(text(SimpleDateFormat("M/d HH:mm", Locale.TAIWAN).format(Date(n.id)) + (if (n.source.isNotBlank()) "・來自 ${n.source}" else ""), 12f, sub))
        for (h in n.items) {
            val r = row().apply { setPadding(0, dp(8), 0, 0) }
            r.addView(text(Fmt.text(h), 14.5f), lp(0, weight = 1f, end = 8))
            val w = Act.choices(h).first()
            r.addView(btn(w, size = 13f) { Act.run(this@MainActivity, w, h, n.title, n.items, n.text) }, lp(-2))
            b.addView(r)
        }
        b.addView(flow(
            btn(if (n.done) "改回未完成" else "完成", size = 13f) { n.done = !n.done; Store.put(c, n); notes() },
            btn("原文", size = 13f) { AlertDialog.Builder(c).setTitle("原文").setMessage(n.text.ifBlank { "（沒有）" }).setPositiveButton("好", null).setNeutralButton("複製") { _, _ -> Act.copy(c, n.text) }.show() },
            btn("分享", size = 13f) {
                val s = (listOf(n.title) + n.items.map { "${it.kind.label}：${Fmt.text(it)}" }).filter { it.isNotBlank() }.joinToString("\n")
                go(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, s.ifBlank { n.text }), "分享"))
            },
            btn("刪除", size = 13f) {
                AlertDialog.Builder(c).setMessage("刪除「${n.heading()}」？刪掉就找不回來。").setPositiveButton("刪除") { _, _ -> Store.remove(c, n.id); notes() }.setNegativeButton("取消", null).show()
            }
        ), lp(top = 10))
        b
    }

    private fun paste() {
        val t = getSystemService(ClipboardManager::class.java).primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(this)?.toString()
        if (t.isNullOrBlank()) { Toast.makeText(this, "剪貼簿沒有文字，先去複製一段", Toast.LENGTH_LONG).show(); return }
        startActivity(Intent(this, PanelActivity::class.java).setAction(PanelActivity.PASTE).putExtra("t", t))
    }

    private fun details() = go(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
    private fun url(u: String) = go(Intent(Intent.ACTION_VIEW, Uri.parse(u)))
    private fun go(i: Intent) = Act.open(this, i)
}
