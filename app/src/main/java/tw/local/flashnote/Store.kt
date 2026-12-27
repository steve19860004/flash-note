package tw.local.flashnote

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.LocalDateTime

/** 一則閃記。資料只存在 App 自己的資料夾（notes.json）。 */
class Note(
    val id: Long, var title: String, val source: String,
    val items: List<Parser.Hit>, val text: String, var done: Boolean = false
) {
    fun heading() = title.ifBlank { items.firstOrNull()?.let { Fmt.text(it) } ?: text.trim().take(24) }
    fun matches(q: String) = q.isBlank() || listOf(title, source, text).any { it.contains(q, true) } ||
        items.any { Fmt.text(it).contains(q, true) || it.text.filter(Char::isLetterOrDigit).contains(q.filter(Char::isLetterOrDigit).ifEmpty { q }, true) }

    fun json(): JSONObject = JSONObject().put("id", id).put("title", title).put("src", source).put("text", text).put("done", done)
        .put("items", JSONArray(items.map {
            JSONObject().put("k", it.kind.name).put("t", it.text).put("at", it.at?.toString() ?: "").put("day", it.allDay).put("n", it.note)
        }))

    companion object {
        fun of(o: JSONObject): Note {
            val a = o.optJSONArray("items") ?: JSONArray()
            val items = (0 until a.length()).mapNotNull { i ->
                runCatching {
                    val x = a.getJSONObject(i)
                    Parser.Hit(Parser.Kind.valueOf(x.getString("k")), x.optString("t"),
                        x.optString("at").ifEmpty { null }?.let { LocalDateTime.parse(it) }, x.optBoolean("day"), x.optString("n"))
                }.getOrNull()
            }
            return Note(o.getLong("id"), o.optString("title"), o.optString("src"), items, o.optString("text"), o.optBoolean("done"))
        }
    }
}

object Store {
    private var cache: MutableList<Note>? = null
    private fun file(c: Context) = File(c.filesDir, "notes.json")

    @Synchronized fun all(c: Context): List<Note> = load(c).toList()

    private fun load(c: Context): MutableList<Note> = cache ?: run {
        val f = file(c)
        val list = mutableListOf<Note>()
        if (f.exists()) runCatching {
            val a = JSONArray(f.readText())
            for (i in 0 until a.length()) runCatching { list += Note.of(a.getJSONObject(i)) }
        }.onFailure { f.copyTo(File(c.filesDir, "notes.bad.json"), true) }   // 檔案壞掉時留一份，不要直接蓋掉
        cache = list
        list
    }

    @Synchronized fun put(c: Context, n: Note): Boolean {
        val l = load(c); l.removeAll { it.id == n.id }; l.add(n); return save(c)
    }

    @Synchronized fun remove(c: Context, id: Long): Boolean { load(c).removeAll { it.id == id }; return save(c) }

    private fun save(c: Context): Boolean = runCatching {
        val l = load(c); l.sortByDescending { it.id }
        val tmp = File(c.filesDir, "notes.tmp")
        tmp.writeText(JSONArray(l.map { it.json() }).toString())
        check(tmp.renameTo(file(c)))
    }.isSuccess
}
