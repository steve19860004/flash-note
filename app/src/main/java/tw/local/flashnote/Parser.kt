package tw.local.flashnote

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit

/**
 * 從文字抓出時間、地址、電話、取件碼。全部用規則在手機上算，不連網、不用 AI。
 * 輸入格式：一則訊息（或一個文字區塊）中間換行用 \n，不同區塊用空白行隔開。
 */
object Parser {
    enum class Kind(val label: String) { CODE("取件碼"), TIME("時間"), PLACE("地址"), PHONE("電話") }   // 順序＝面板上的排列

    /** at 只有時間才有；allDay＝只抓到日期；note＝要請使用者確認的地方 */
    data class Hit(val kind: Kind, val text: String, val at: LocalDateTime? = null, val allDay: Boolean = false, val note: String = "")

    private const val H = "\\u4e00-\\u9fff"

    // ── 電話（台灣） ──
    private val MOBILE = Regex("(?<![\\dA-Za-z])(?:\\+?886[- ]?|0)9\\d{2}[- ]?\\d{3}[- ]?\\d{3}(?!\\d)")
    private val FREE = Regex("(?<!\\d)080[09][- ]?\\d{3}[- ]?\\d{3}(?!\\d)")
    private val LAND = Regex("(?<![\\dA-Za-z])\\(?0(?:826|836|37|49|82|89|[2-8])\\)?[- ]?\\d{3,4}[- ]?\\d{3,4}(?!\\d)(?: ?(?:#|分機|轉|ext\\.?) ?(\\d{1,6}))?")

    // ── 地址 ──
    private const val NUM = " ?\\d{1,4}(?:[-之]\\d{1,3})? ?號(?:之\\d{1,3})?(?: ?(?:地下|B)?\\d{1,3} ?(?:樓|[Ff](?![A-Za-z]))(?:之\\d{1,3})?)?"
    private val ROAD = Regex("[$H]{1,18}\\d{0,2}(?:路|街|大道)(?: ?[一二三四五六七八九十\\d]{1,2} ?段)?(?: ?\\d{1,4} ?巷)?(?: ?\\d{1,4} ?弄)?$NUM")
    private val VILLAGE = Regex("[$H]{2,14}[里村](?: ?\\d{1,3} ?鄰)?[$H]{0,6}$NUM")
    private val CITY = Regex("(?:[臺台][北中南東]|新北|桃園|高雄|基隆|新竹|嘉義|苗栗|彰化|南投|雲林|屏東|宜蘭|花蓮|澎湖|金門|連江)[市縣]")
    private val LEAD = Regex(".*(?:地址|住址|地點|位置|位於|[在到住是去於為送來約])")

    // ── 取件碼。驗證碼（OTP）故意不抓，那種東西不該存起來 ──
    private val CODE = Regex("(取件碼|取件編號|取件號碼|取件代碼|取貨碼|取貨編號|取貨號碼|取餐碼|取餐號碼|取餐編號|取餐號|提貨碼|領取碼|開箱碼|開門碼|號碼牌|訂位代號|訂位代碼|取票號碼|取票序號)[\\s:為是]*[「【\\[]?\\s*([A-Za-z0-9](?:[A-Za-z0-9-]{0,15}[A-Za-z0-9]))")

    // ── 時間 ──
    private const val PER = "凌晨|清晨|早上|上午|中午|下午|傍晚|晚上"
    private val DATE = Regex(
        "(?<!\\d)(20\\d{2})[/.\\-年] ?(\\d{1,2})[/.\\-月] ?(\\d{1,2})日?(?!\\d)" +              // 1-3 年月日
            "|(?<!\\d)(\\d{1,2}) ?月 ?(\\d{1,2}) ?[日號]?" +                                     // 4-5
            "|(?<![\\d/.])(\\d{1,2})/(\\d{1,2})(?![\\d/])(?! ?[台臺個組坪件顆條片噸人份支])" +                                    // 6-7
            "|(大後天|後天|明天|明日|明早|明晚|今天|今日|今早|今晚)" +                              // 8
            "|(下下個?|下個?|這個?|本)?(?:週|周|禮拜|星期)([一二三四五六日天])" +                    // 9-10
            "|(?<!\\d)(\\d{1,2}) ?[號日](?= ?(?:$PER|\\d{1,2} ?[:點]))"                          // 11
    )
    private val TIME = Regex(
        "($PER)? ?(?:(?<!\\d)(\\d{1,2}) ?[-~到至] ?)?(?:(?<!\\d)(\\d{1,2})|(十[一二]?|[一二兩三四五六七八九])) ?(?::([0-5]\\d)(?::\\d{2})?(?!\\d)|點(?:(半)|(\\d{1,2}) ?分?|([一三])刻)?(?!心|餐|數|名|選|擊|開))"
    )
    private const val CN = "一二三四五六七八九十"

    fun normalize(s: String): String = buildString(s.length) {
        for (c in s) append(when {
            c in '\uFF01'..'\uFF5E' -> c - 0xFEE0
            c == '\u3000' || c == '\u00A0' || c == '\t' -> ' '
            c == '–' || c == '—' || c == '‐' || c == '－' -> '-'
            c == '～' || c == '〜' -> '~'
            c == '\r' -> '\n'
            else -> c
        })
    }.replace("点", "點")

    fun parse(raw: String, now: LocalDateTime): List<Hit> {
        val text = normalize(raw)
        val out = mutableListOf<Hit>()
        val places = mutableListOf<String>()
        for (block in text.split(Regex("\n\\s*\n"))) {
            for (m in CODE.findAll(block)) if (m.groupValues[2].any { it.isDigit() })
                out += Hit(Kind.CODE, m.groupValues[2], note = m.groupValues[1])
            // 地址常常在訊息裡換行，所以先把換行接起來再找
            places += findPlaces(block.replace("\n", ""))
            for (line0 in block.split('\n')) {
                var line = line0
                for (re in listOf(MOBILE, FREE, LAND)) line = re.replace(line) { m ->
                    val ext = if (re === LAND) m.groupValues[1] else ""
                    val main = m.value.replace(Regex(" ?(?:#|分機|轉|ext).*"), "")
                    val d = main.filter { it.isDigit() }.replace(Regex("^886"), "0")
                    if (d.length in 9..10) {
                        out += Hit(Kind.PHONE, pretty(d) + if (ext.isEmpty()) "" else " 分機 $ext")
                        " ".repeat(m.value.length)
                    } else m.value
                }
                line = ROAD.replace(line) { " ".repeat(it.value.length) }
                out += findTimes(line, now)
            }
        }
        // 「台中市文心路5號」和「文心路5號」留完整的那個
        for (p in places.distinct()) if (places.none { it != p && it.contains(p) }) out += Hit(Kind.PLACE, p)
        return out.distinctBy { listOf(it.kind, it.at ?: it.text, it.allDay) }.sortedBy { it.kind.ordinal }
    }

    private fun pretty(d: String) = when {
        d.startsWith("09") -> "${d.take(4)}-${d.substring(4, 7)}-${d.substring(7)}"
        d.startsWith("080") -> "${d.take(4)}-${d.substring(4, 7)}-${d.substring(7)}"
        else -> {
            val a = listOf("0826", "0836", "037", "049", "082", "089").firstOrNull { d.startsWith(it) } ?: d.take(2)
            val r = d.substring(a.length)
            "$a-${r.dropLast(4)}-${r.takeLast(4)}"
        }
    }

    private fun findPlaces(s: String): List<String> {
        val res = mutableListOf<String>()
        var rest = s
        for (m in ROAD.findAll(s)) { res += clean(m.value); rest = rest.replace(m.value, "，") }
        for (m in VILLAGE.findAll(rest)) if (CITY.containsMatchIn(m.value) || m.value.contains("鄰")) res += clean(m.value)
        return res.filter { it.length >= 5 }
    }

    /** 去掉地址前面黏著的話，例如「我家在中山路5號」→「中山路5號」 */
    private fun clean(v0: String): String {
        val v = v0.replace(" ", "")
        CITY.find(v)?.let { return v.substring(it.range.first) }
        val cut = Regex("路|街|大道|里|村").find(v)?.range?.first ?: return v
        val head = v.substring(0, cut)
        val lead = LEAD.find(head)?.value ?: return v
        val left = v.substring(lead.length)
        return if (head.length - lead.length >= 1) left else v
    }

    private class D(val range: IntRange, val date: LocalDate, val pm: Boolean?)

    private fun findDates(s: String, today: LocalDate): List<D> = DATE.findAll(s).mapNotNull { m ->
        val g = m.groupValues
        val d: LocalDate? = runCatching {
            when {
                g[1].isNotEmpty() -> LocalDate.of(g[1].toInt(), g[2].toInt(), g[3].toInt())
                g[4].isNotEmpty() -> near(today, g[4].toInt(), g[5].toInt())
                g[6].isNotEmpty() -> near(today, g[6].toInt(), g[7].toInt())
                g[8].isNotEmpty() -> today.plusDays(when { g[8] == "大後天" -> 3L; g[8] == "後天" -> 2L; g[8].startsWith("明") -> 1L; else -> 0L })
                g[10].isNotEmpty() -> {
                    val w = DayOfWeek.of(if (g[10] == "天" || g[10] == "日") 7 else CN.indexOf(g[10]) + 1)
                    val mon = today.with(DayOfWeek.MONDAY)
                    val t = mon.plusDays(w.value - 1L)
                    when {
                        g[9].startsWith("下下") -> t.plusWeeks(2)
                        g[9].startsWith("下") -> t.plusWeeks(1)
                        g[9].isNotEmpty() -> t
                        else -> if (t.isBefore(today)) t.plusWeeks(1) else t
                    }
                }
                else -> { val n = g[11].toInt(); val t = today.withDayOfMonth(1).let { f -> if (n < today.dayOfMonth) f.plusMonths(1) else f }; t.withDayOfMonth(n) }
            }
        }.getOrNull()
        d?.let { D(m.range, it, when { g[8].endsWith("晚") -> true; g[8].endsWith("早") -> false; else -> null }) }
    }.toList()

    /** 沒寫年份：已經過了兩個月以上就當明年 */
    private fun near(today: LocalDate, m: Int, d: Int): LocalDate {
        val t = LocalDate.of(today.year, m, d)
        return if (ChronoUnit.DAYS.between(t, today) > 60) t.plusYears(1) else t
    }

    private fun findTimes(s: String, now: LocalDateTime): List<Hit> {
        val dates = findDates(s, now.toLocalDate())
        val times = TIME.findAll(s).filter { m ->
            // 「便宜一點」「早一點」不是時間；沒寫上午下午的「一點」要旁邊有日期才算
            val cn = m.groupValues[4]
            val before = s.getOrNull(m.range.first - 1)
            !(cn.isNotEmpty() && m.groupValues[1].isEmpty() &&
                (before != null && before in "早晚快慢有宜大小多少好差高低近遠貴重輕亮暗冷熱這那幾第加" || (dates.isEmpty() && cn == "一")))
        }.toList()
        if (dates.isEmpty() && times.isEmpty()) return emptyList()
        // 整行只有一個時間或一個日期，多半是聊天室的發送時間、日期分隔線，不要抓
        var bare = s
        for (m in dates.map { it.range } + times.map { it.range }) bare = bare.replaceRange(m, " ".repeat(m.last - m.first + 1))
        bare = bare.replace(Regex("已讀|星期|週|[()\\[\\]\\s·・|,.\\d一二三四五六日]"), "")
        if (bare.isEmpty() && (dates.isEmpty() || times.isEmpty())) return emptyList()

        val used = mutableSetOf<D>()
        val out = mutableListOf<Hit>()
        for (m in times) {
            val g = m.groupValues
            var h = g[2].toIntOrNull() ?: g[3].toIntOrNull() ?: when (g[4]) { "兩" -> 2; "十" -> 10; "十一" -> 11; "十二" -> 12; else -> CN.indexOf(g[4]) + 1 }
            val end = g[2].isNotEmpty()
            val min = when { g[5].isNotEmpty() -> g[5].toInt(); end -> 0; g[6].isNotEmpty() -> 30; g[7].isNotEmpty() -> g[7].toInt(); g[8].isNotEmpty() -> if (g[8] == "一") 15 else 45; else -> 0 }
            if (h > 24 || min > 59) continue
            fun gap(d: D) = if (d.range.last < m.range.first) m.range.first - d.range.last else 3 + d.range.first - m.range.last
            val d = dates.filter { gap(it) in 0..14 }.minByOrNull { gap(it) }
            val notes = mutableListOf<String>()
            var plus = 0L
            val per = g[1].ifEmpty { when (d?.pm) { true -> "晚上"; false -> "早上"; else -> "" } }
            when (per) {
                "下午", "傍晚" -> if (h < 12) h += 12
                "晚上" -> if (h == 12) { h = 0; plus = 1 } else if (h < 12) h += 12
                "中午" -> if (h < 10) h += 12
                "凌晨", "清晨" -> if (h == 12) h = 0
                "早上", "上午" -> {}
                else -> if (h in 1..6 && !g[3].startsWith("0") && !g[2].startsWith("0")) { h += 12; notes += "沒寫上午下午，先當下午" }
            }
            if (h == 24) { h = 0; plus = 1 }
            if (end) notes += "原文是一段時間，先用開始的時間"
            var at = (d?.date ?: now.toLocalDate()).atTime(h, min).plusDays(plus)
            if (d == null) {
                if (at.isBefore(now)) { at = at.plusDays(1); notes += "沒寫日期，今天已經過了，先當明天" } else notes += "沒寫日期，先當今天"
            } else used += d
            out += Hit(Kind.TIME, "", at, false, notes.joinToString("；"))
        }
        for (d in dates) if (d !in used) out += Hit(Kind.TIME, "", d.date.atStartOfDay(), true)
        return out
    }
}
