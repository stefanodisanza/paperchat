package app.paperchat.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** A starred message, with a copy of what it said: it stays readable even when far back in the chat. */
data class Starred(
    val chatId: Long,
    val messageId: Long,
    val date: Long,
    val text: String,
    val sender: String,
    val outgoing: Boolean,
    /** "photo", "file", "voice", "video" or "" for text. */
    val media: String = "",
    val fileId: Int = 0,
    val fileName: String = "",
)

/**
 * Starred messages ("preferiti"): kept by PaperChat on this phone (Telegram has no per-chat stars),
 * in a small JSON file in the app's private storage. They are listed in the profile, "Preferiti" tab.
 */
class Stars(context: Context) {
    private val file = File(context.applicationContext.filesDir, "starred.json")

    @Synchronized
    private fun load(): MutableList<Starred> {
        if (!file.exists()) return mutableListOf()
        return runCatching {
            val a = JSONArray(file.readText())
            (0 until a.length()).map { i ->
                val o = a.getJSONObject(i)
                Starred(o.getLong("chat"), o.getLong("id"), o.getLong("date"), o.optString("text"), o.optString("sender"),
                    o.optBoolean("out"), o.optString("media"), o.optInt("file"), o.optString("name"))
            }.toMutableList()
        }.getOrDefault(mutableListOf())
    }

    @Synchronized
    private fun save(list: List<Starred>) {
        val a = JSONArray()
        list.forEach { s ->
            a.put(JSONObject().put("chat", s.chatId).put("id", s.messageId).put("date", s.date).put("text", s.text)
                .put("sender", s.sender).put("out", s.outgoing).put("media", s.media).put("file", s.fileId).put("name", s.fileName))
        }
        file.writeText(a.toString())
    }

    fun isStarred(chatId: Long, messageId: Long) = load().any { it.chatId == chatId && it.messageId == messageId }

    fun ids(chatId: Long): Set<Long> = load().filter { it.chatId == chatId }.map { it.messageId }.toSet()

    /** Stars or unstars [m]; returns true when it is now starred. */
    fun toggle(m: Message): Boolean {
        val list = load()
        val i = list.indexOfFirst { it.chatId == m.chatId && it.messageId == m.id }
        if (i >= 0) { list.removeAt(i); save(list); return false }
        val (kind, fileId, name) = when (val media = m.media) {
            is Media.Photo -> Triple("photo", media.fileId, "")
            is Media.Document -> Triple("file", media.fileId, media.name)
            is Media.Voice -> Triple("voice", media.fileId, "")
            is Media.Video -> Triple("video", media.fileId, "")
            is Media.VideoNote -> Triple("video", media.fileId, "")
            else -> Triple("", 0, "")
        }
        list += Starred(m.chatId, m.id, m.date, m.text, m.sender, m.outgoing, kind, fileId, name)
        save(list)
        return true
    }

    /** Starred messages of a chat, newest first. */
    fun list(chatId: Long): List<Starred> = load().filter { it.chatId == chatId }.sortedByDescending { it.date }
}
