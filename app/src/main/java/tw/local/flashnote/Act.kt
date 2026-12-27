package tw.local.flashnote

import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.CalendarContract
import android.widget.Toast
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

object Fmt {
    private val DAY = DateTimeFormatter.ofPattern("M/d（EEEEE）", Locale.TAIWAN)
    private val HM = DateTimeFormatter.ofPattern("HH:mm")
    fun text(h: Parser.Hit): String {
        val at = h.at ?: return h.text
        val y = if (at.year != java.time.LocalDate.now().year) "${at.year}/" else ""
        return y + at.format(DAY) + if (h.allDay) " 整天" else " " + at.format(HM)
    }
}

/** 任意門：每種重點能直接做的事 */
object Act {
    fun choices(h: Parser.Hit): List<String> = when (h.kind) {
        Parser.Kind.TIME -> listOf("加行事曆")
        Parser.Kind.PLACE -> listOf("導航", "看地圖")
        Parser.Kind.PHONE -> listOf("撥號", "傳簡訊")
        Parser.Kind.CODE -> listOf("釘在通知列")
    } + "複製"

    fun run(a: Activity, what: String, h: Parser.Hit, title: String, items: List<Parser.Hit>, body: String) {
        when (what) {
            "加行事曆" -> calendar(a, h, title, items, body)
            "導航" -> open(a, Intent(Intent.ACTION_VIEW, Uri.parse("google.navigation:q=" + Uri.encode(h.text))),
                Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=" + Uri.encode(h.text))))
            "看地圖" -> map(a, h.text)
            "撥號" -> open(a, Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", dial(h.text), null)))
            "傳簡訊" -> open(a, Intent(Intent.ACTION_SENDTO, Uri.fromParts("smsto", dial(h.text).substringBefore(","), null)))
            "釘在通知列" -> Pin.show(a, h.text, h.note.ifBlank { "取件碼" }, title)
            "複製" -> copy(a, Fmt.text(h))
        }
    }

    private fun dial(s: String) = s.replace(" 分機 ", ",").filter { it.isDigit() || it == ',' }

    fun map(a: Activity, q: String) = open(a, Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=" + Uri.encode(q.take(200)))),
        Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/maps/search/?api=1&query=" + Uri.encode(q.take(200)))))

    fun search(a: Activity, q: String) = open(a, Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/search?q=" + Uri.encode(q.take(200)))))

    fun copy(c: Context, s: String) {
        c.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("一鍵閃記", s))
        Toast.makeText(c, "已複製", Toast.LENGTH_SHORT).show()
    }

    private fun calendar(a: Activity, h: Parser.Hit, title: String, items: List<Parser.Hit>, body: String) {
        val at = h.at ?: return
        // 整天的行程，系統規定用 UTC 的零點
        val start = if (h.allDay) at.toLocalDate().atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli()
        else at.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val i = Intent(Intent.ACTION_INSERT, CalendarContract.Events.CONTENT_URI)
            .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, start)
            .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, start + if (h.allDay) 86_400_000L else 3_600_000L)
            .putExtra(CalendarContract.EXTRA_EVENT_ALL_DAY, h.allDay)
            .putExtra(CalendarContract.Events.TITLE, title)
        items.firstOrNull { it.kind == Parser.Kind.PLACE }?.let { i.putExtra(CalendarContract.Events.EVENT_LOCATION, it.text) }
        val phones = items.filter { it.kind == Parser.Kind.PHONE }.joinToString("\n") { "電話：" + it.text }
        i.putExtra(CalendarContract.Events.DESCRIPTION, listOf(phones, body.trim().take(1000)).filter { it.isNotBlank() }.joinToString("\n\n"))
        open(a, i)
    }

    /** 依序試，全部打不開才說 */
    fun open(a: Activity, vararg tries: Intent) {
        for (i in tries) if (runCatching { a.startActivity(i) }.isSuccess) return
        Toast.makeText(a, "找不到可以打開的 App", Toast.LENGTH_LONG).show()
    }
}

/** 取件碼釘在通知列，到店裡下拉就看得到 */
object Pin {
    private const val CH = "pin"
    fun show(c: Context, code: String, kind: String, title: String) {
        val nm = c.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CH, "釘選的取件碼", NotificationManager.IMPORTANCE_LOW))
        if (!nm.areNotificationsEnabled()) { Toast.makeText(c, "請先允許一鍵閃記的通知", Toast.LENGTH_LONG).show(); return }
        val id = code.hashCode()
        val done = PendingIntent.getBroadcast(c, id, Intent(c, Done::class.java).putExtra("id", id), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val open = PendingIntent.getActivity(c, 0, Intent(c, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        nm.notify(id, Notification.Builder(c, CH).setSmallIcon(R.drawable.ic_tile).setContentTitle(code)
            .setContentText(listOf(kind, title).filter { it.isNotBlank() }.joinToString("・"))
            .setContentIntent(open).setOngoing(true)
            .addAction(Notification.Action.Builder(null, "取好了", done).build()).build())
        Toast.makeText(c, "已釘在通知列", Toast.LENGTH_SHORT).show()
    }

    class Done : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) = c.getSystemService(NotificationManager::class.java).cancel(i.getIntExtra("id", 0))
    }
}
