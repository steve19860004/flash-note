package tw.local.flashnote

import android.app.Activity
import android.app.AlertDialog
import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Toast
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions
import java.time.LocalDateTime

/** 抓到的重點：先讓使用者看過、改過，按「存起來」才存 */
class PanelActivity : Activity() {
    companion object {
        const val SHOT = "tw.local.flashnote.SHOT"
        const val PASTE = "tw.local.flashnote.PASTE"
        @Volatile var shownAt = 0L
        @Volatile var front = 0
    }

    private lateinit var ui: Ui
    private lateinit var head: LinearLayout
    private lateinit var body: LinearLayout
    private lateinit var foot: LinearLayout
    private var whole = false   // 選取、貼上、分享進來的，才顯示「整段文字」
    private var text = ""
    private var source = ""
    private var image: Bitmap? = null
    private var items = mutableListOf<Parser.Hit>()
    private var title = ""
    private var status = ""
    private var reading = false
    private var ocrDone = false

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        ui = Ui(this)
        val back = FrameLayout(this).apply { setBackgroundColor(0x99000000.toInt()); setOnClickListener { finish() } }
        val sheet = ui.col().apply { background = ui.round(ui.page, 22); isClickable = true; setPadding(ui.dp(16), ui.dp(16), ui.dp(16), ui.dp(14)) }
        val scroll = object : ScrollView(this) {
            // 重點多的時候只有中間會捲，下面的標題和「存起來」一直看得到
            override fun onMeasure(w: Int, h: Int) = super.onMeasure(w, MeasureSpec.makeMeasureSpec(
                minOf(MeasureSpec.getSize(h), resources.displayMetrics.heightPixels * 6 / 10), MeasureSpec.AT_MOST))
        }.apply { isVerticalScrollBarEnabled = false }
        head = ui.col(); body = ui.col(); foot = ui.col()
        scroll.addView(body)
        sheet.addView(head)
        sheet.addView(scroll, LinearLayout.LayoutParams(-1, -2, 1f))
        sheet.addView(foot)
        back.addView(sheet, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM).apply { setMargins(ui.dp(8), ui.dp(24), ui.dp(8), ui.dp(8)) })
        setContentView(back)
        ui.insets(back)
        load(intent)
    }

    override fun onNewIntent(i: Intent) { super.onNewIntent(i); setIntent(i); load(i) }
    override fun onResume() { super.onResume(); shownAt = System.currentTimeMillis(); front = 1; FlashService.instance?.panel(true) }
    override fun onPause() { super.onPause(); front = 0; FlashService.instance?.panel(false) }

    private fun load(i: Intent) {
        text = ""; source = ""; image = null; items.clear(); title = ""; status = ""; ocrDone = false; reading = false
        whole = i.action != SHOT
        when (i.action) {
            SHOT -> { text = Shot.text; source = Shot.source; image = Shot.image; Shot.clear() }
            Intent.ACTION_PROCESS_TEXT -> { text = i.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT)?.toString() ?: ""; source = "選取的文字" }
            PASTE -> { text = i.getStringExtra("t") ?: ""; source = "貼上的文字" }
            Intent.ACTION_SEND -> {
                source = "分享"
                text = i.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString() ?: ""
                @Suppress("DEPRECATION") val u = i.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)
                if (u != null) image = runCatching {
                    ImageDecoder.decodeBitmap(ImageDecoder.createSource(contentResolver, u)) { d, info, _ ->
                        d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                        val m = maxOf(info.size.width, info.size.height)
                        if (m > 2600) d.setTargetSize(info.size.width * 2600 / m, info.size.height * 2600 / m)
                    }
                }.getOrNull()
            }
        }
        items += Parser.parse(text, LocalDateTime.now())
        // 讀不到字（例如圖片、有些 App 不給讀），自動改用圖片辨識
        if (items.isEmpty() && image != null) ocr() else render()
    }

    private fun ocr() {
        val b = image ?: return
        reading = true; render()
        val rec = TextRecognition.getClient(ChineseTextRecognizerOptions.Builder().build())
        rec.process(InputImage.fromBitmap(b, 0))
            .addOnSuccessListener { r ->
                val t = r.textBlocks.joinToString("\n\n") { bl -> bl.lines.joinToString("\n") { it.text } }
                val add = Parser.parse(t, LocalDateTime.now()).filter { n -> items.none { it.kind == n.kind && it.text == n.text && it.at == n.at } }
                items += add; items.sortBy { it.kind.ordinal }
                status = if (add.isEmpty()) "圖片裡沒有找到其他重點" else "從圖片多抓到 ${add.size} 個，圖片辨識可能有錯字，請核對"
                if (text.isBlank()) text = t else if (t.isNotBlank()) text += "\n\n── 圖片文字 ──\n$t"
            }
            .addOnFailureListener { status = "圖片辨識失敗：" + (it.message ?: "") }
            .addOnCompleteListener { rec.close(); reading = false; ocrDone = true; if (!isDestroyed) render() }
    }

    private fun render(): Unit = with(ui) {
        head.removeAllViews(); body.removeAllViews(); foot.removeAllViews()
        val top = row()
        top.addView(text(when { reading -> "正在看圖片…"; items.isEmpty() -> "沒有抓到重點"; else -> "抓到 ${items.size} 個重點" }, 20f, bold = true), lp(0, weight = 1f))
        top.addView(btn("關閉") { finish() }, lp(-2))
        head.addView(top)
        if (status.isNotEmpty()) head.addView(text(status, 13f, warn), lp(top = 4))
        if (items.isEmpty() && !reading) body.addView(text("可以用下面的按鈕處理整段文字，或存起來之後再看。", 13.5f, sub), lp(top = 4))

        items.toList().forEach { body.addView(item(it), lp(top = 10)) }

        val all = this@PanelActivity.text.trim()
        if (all.isNotEmpty() && whole) {
            val b = box(14)
            b.addView(text("整段文字", 12.5f, sub))
            b.addView(text(all.take(120) + if (all.length > 120) "…" else "", 13.5f), lp(top = 2))
            b.addView(flow(btn("看地圖", size = 13.5f) { Act.map(this@PanelActivity, all) }, btn("Google 搜尋", size = 13.5f) { Act.search(this@PanelActivity, all) }, btn("複製", size = 13.5f) { Act.copy(this@PanelActivity, all) }), lp(top = 8))
            body.addView(b, lp(top = 10))
        }

        foot.addView(EditText(c).apply {
            hint = "標題，例如：王先生 冷氣不冷"; textSize = 15f; setTextColor(ink); setHintTextColor(sub); isSingleLine = true
            background = round(card, 10); setPadding(dp(14), dp(12), dp(14), dp(12)); setText(title)
            watch { title = it }
        }, lp(top = 10))
        val bar = row()
        if (image != null && !ocrDone && !reading) bar.addView(btn("圖片再抓一次") { ocr() }, lp(0, weight = 1f, end = 8))
        else if (all.isNotEmpty()) bar.addView(btn("看原文") { AlertDialog.Builder(c).setTitle("原文").setMessage(all).setPositiveButton("好", null).setNeutralButton("複製") { _, _ -> Act.copy(c, all) }.show() }, lp(0, weight = 1f, end = 8))
        bar.addView(btn("存起來", primary = true) { save() }, lp(0, weight = 1f))
        foot.addView(bar, lp(top = 10))
    }

    private fun item(h0: Parser.Hit): View = with(ui) {
        var h = h0
        fun swap(n: Parser.Hit) { val i = items.indexOf(h); if (i >= 0) items[i] = n; h = n }
        val b = box(14)
        val top = row()
        top.addView(text(if (h.kind == Parser.Kind.CODE && h.note.isNotBlank()) h.note else h.kind.label, 12.5f, sub, true), lp(0, weight = 1f))
        top.addView(text("✕", 16f, sub).apply { setPadding(dp(14), dp(4), dp(4), dp(4)); contentDescription = "不要這一項"; setOnClickListener { items.remove(h); render() } }, lp(-2))
        b.addView(top)
        if (h.kind == Parser.Kind.TIME) {
            b.addView(text(Fmt.text(h) + "  ✎", 19f, bold = true).apply { contentDescription = "修改時間"; setOnClickListener { pickTime(h) { swap(it); render() } } })
            if (h.note.isNotBlank()) b.addView(text("⚠ " + h.note, 12.5f, warn), lp(top = 2))
        } else b.addView(EditText(c).apply {
            setText(h.text); textSize = 18f; setTextColor(ink); background = null; setPadding(0, dp(2), 0, dp(2))
            watch { swap(h.copy(text = it)) }
        })
        b.addView(flow(*Act.choices(h).mapIndexed { i, w -> btn(w, i == 0, 13.5f) { Act.run(this@PanelActivity, w, h, title, items, this@PanelActivity.text) } }.toTypedArray()), lp(top = 8))
        b
    }

    private fun pickTime(h: Parser.Hit, done: (Parser.Hit) -> Unit) {
        val at = h.at ?: return
        DatePickerDialog(this, { _, y, m, d ->
            TimePickerDialog(this, { _, hh, mm -> done(h.copy(at = LocalDateTime.of(y, m + 1, d, hh, mm), allDay = false, note = "")) },
                if (h.allDay) 9 else at.hour, at.minute, true).show()
        }, at.year, at.monthValue - 1, at.dayOfMonth).show()
    }

    private fun EditText.watch(f: (String) -> Unit) = addTextChangedListener(object : TextWatcher {
        override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
        override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
        override fun afterTextChanged(s: Editable?) = f(s?.toString() ?: "")
    })

    private fun save() {
        if (items.isEmpty() && text.isBlank() && title.isBlank()) { finish(); return }
        val keep = items.filter { it.at != null || it.text.isNotBlank() }
        val ok = Store.put(this, Note(System.currentTimeMillis(), title.trim(), source, keep, text.trim()))
        Toast.makeText(this, if (ok) "存好了，在一鍵閃記裡找得到" else "存檔失敗，手機空間可能不足", Toast.LENGTH_SHORT).show()
        if (ok) finish()
    }
}
