package app.paperchat.ui

import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import app.paperchat.MainActivity
import app.paperchat.R
import app.paperchat.data.Chat
import app.paperchat.data.MUTE_FOREVER
import app.paperchat.data.MUTE_FOREVER_THRESHOLD
import app.paperchat.data.Person
import app.paperchat.data.Topic
import app.paperchat.notify.SoundPlayer
import app.paperkit.Ink
import app.paperkit.Prefs
import app.paperkit.Screen
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val Screen.main get() = act as MainActivity
private val Screen.tg get() = main.tg

/** Opens a chat as Telegram does: groups with topics open on their list of topics. */
fun openChat(act: MainActivity, chat: Chat) {
    act.push(if (chat.forum) TopicsScreen(act, chat) else ChatScreen(act, chat))
}

/** A row of the Kompakt lists: bold title, small line below, dashed line, inverts when pressed. */
internal fun Screen.listRow(title: String, subtitle: String, trailing: String = "", onLong: (() -> Unit)? = null, onClick: () -> Unit): View {
    val cell = Ink.column(act)
    val content = Ink.column(act).apply {
        gravity = Gravity.CENTER_VERTICAL
        setPadding(Ink.dp(act, 8), 0, Ink.dp(act, 8), 0)
        background = Kit.pressable(act, 0)
        isClickable = true
        contentDescription = title
        setOnClickListener { onClick() }
        if (onLong != null) setOnLongClickListener { onLong(); true }
    }
    val top = Ink.row(act)
    top.addView(Kit.text(act, title, bold = true).apply { setTextColor(Ink.colors); isDuplicateParentStateEnabled = true },
        LinearLayout.LayoutParams(0, -2, 1f))
    if (trailing.isNotEmpty()) top.addView(Kit.text(act, trailing, Kit.SMALL).apply {
        setTextColor(Ink.colors); isDuplicateParentStateEnabled = true
    }, LinearLayout.LayoutParams(-2, -2).apply { marginStart = Ink.dp(act, 8) })
    content.addView(top, Ink.full())
    if (subtitle.isNotEmpty()) content.addView(Kit.small(act, subtitle).apply { setTextColor(Ink.colors); isDuplicateParentStateEnabled = true }, Ink.full(act, 3))
    cell.addView(content, Ink.fill())
    cell.addView(DashedLine(act), LinearLayout.LayoutParams(-1, Ink.dp(act, 2)))
    return cell
}

/** Footer ‹ 1 / 3 › shared by the paged screens of this file. */
private class Pager(screen: Screen, root: LinearLayout, private val onPage: (Int) -> Unit) {
    var page = 0
    private val act = screen.act
    private val prev = Ink.button(act, "‹", Ink.TITLE) { if (page > 0) { page--; act.turned(); onPage(page) } }
        .apply { contentDescription = act.getString(app.paperkit.R.string.paper_prev_desc) }
    private val next = Ink.button(act, "›", Ink.TITLE) { if (page + 1 < pages) { page++; act.turned(); onPage(page) } }
        .apply { contentDescription = act.getString(app.paperkit.R.string.paper_next_desc) }
    private val label = Kit.text(act, "").apply { gravity = Gravity.CENTER }
    private var pages = 1

    init {
        val footer = Ink.row(act).apply { setPadding(Ink.dp(act, 6), Ink.dp(act, 2), Ink.dp(act, 6), Ink.dp(act, 6)) }
        footer.addView(prev, Ink.cell(act, 3)); footer.addView(label, Ink.cell(act, 3)); footer.addView(next, Ink.cell(act, 3))
        root.addView(footer, Ink.full())
    }

    fun update(total: Int, perPage: Int) {
        pages = maxOf(1, (total + perPage - 1) / maxOf(1, perPage))
        page = page.coerceIn(0, pages - 1)
        label.text = "${page + 1} / $pages"
        prev.isEnabled = page > 0
        next.isEnabled = page + 1 < pages
    }
}

// ---- Chat options: mute, sound, archive ----

/**
 * Telegram's chat menu, as a page: mute for 8 hours, 24 hours, 1 week or always (or turn notifications on again),
 * the chat's own sound, and archive. Opened by holding a chat in the list, or from the profile.
 */
class ChatOptionsScreen(act: MainActivity, private val chatId: Long) : Screen(act) {
    var chat: Chat? = null
        private set
    private lateinit var body: LinearLayout

    override fun build(): View {
        val root = Ink.column(act)
        Kit.backBar(act, root, str(R.string.chat_options)) { act.back() }
        body = Ink.column(act).apply { setPadding(dp(14), dp(10), dp(14), dp(10)) }
        root.addView(body, Ink.fill())
        return root
    }

    override fun onShow() = reload()

    private fun reload() {
        act.async(this, { tg.chat(chatId) }) { r -> r.getOrNull()?.let { show(it) } }
    }

    private fun show(c: Chat) {
        chat = c
        body.removeAllViews()
        body.addView(Kit.text(act, c.title, Kit.NAME, bold = true), Ink.full())
        body.addView(Kit.small(act, muteStatus(c)), Ink.full(act, 4))

        body.addView(Kit.text(act, str(R.string.mute_title), bold = true), Ink.full(act, 14))
        listOf(R.string.mute_8h to 8 * 3600, R.string.mute_24h to 24 * 3600, R.string.mute_week to 7 * 24 * 3600, R.string.mute_forever to MUTE_FOREVER)
            .chunked(2).forEach { pair ->
                val row = Ink.row(act)
                pair.forEach { (label, seconds) ->
                    row.addView(Ink.button(act, str(label), Kit.SMALL) { mute(seconds) }, Ink.cell(act, 3))
                }
                body.addView(row, Ink.full())
            }
        body.addView(Ink.button(act, str(R.string.unmute), Kit.SMALL) { mute(0) }.apply { isEnabled = c.mutedFor > 0 }, Ink.full(act, 2))

        body.addView(Ink.button(act, str(R.string.ringtone, soundName()), Kit.SMALL) {
            act.push(SoundPickerScreen(main, chatId, c.title))
        }, Ink.full(act, 14))
        body.addView(Ink.button(act, str(if (c.archived) R.string.unarchive_chat else R.string.archive_chat), Kit.SMALL) {
            act.async(this, { tg.archive(chatId, !c.archived) }) { r ->
                r.onSuccess { act.notice(str(if (c.archived) R.string.unarchived else R.string.archived)); reload() }
                    .onFailure { act.notice(it.message ?: str(app.paperkit.R.string.paper_error)) }
            }
        }, Ink.full(act, 8))
    }

    private fun soundName(): String {
        val own = SoundPlayer.chatSound(act, chatId)
        return if (own.isEmpty()) str(R.string.sound_default_for, SoundPlayer.label(act, SoundPlayer.defaultSound(act)))
        else SoundPlayer.label(act, own)
    }

    private fun mute(seconds: Int) {
        act.async(this, { tg.mute(chatId, seconds) }) { r ->
            r.onSuccess { reload() }.onFailure { act.notice(it.message ?: str(app.paperkit.R.string.paper_error)) }
        }
    }

    private fun muteStatus(c: Chat): String = when {
        c.mutedFor <= 0 -> str(R.string.notifications_on)
        c.mutedFor >= MUTE_FOREVER_THRESHOLD -> str(R.string.muted_forever)
        else -> str(R.string.muted_until,
            SimpleDateFormat("d MMM, HH:mm", Locale.getDefault()).format(Date(Dates.now() + c.mutedFor * 1000L)).replace(".", ""))
    }
}

/** Choosing a sound: tap to hear it and choose it. [chatId] 0 = the default sound for all chats. */
class SoundPickerScreen(act: MainActivity, private val chatId: Long, private val chatTitle: String = "") : Screen(act) {
    private lateinit var list: LinearLayout

    override fun build(): View {
        val root = Ink.column(act)
        Kit.backBar(act, root, if (chatId == 0L) str(R.string.sound_title) else chatTitle) { act.back() }
        list = Ink.column(act).apply { setPadding(dp(8), dp(4), dp(8), 0) }
        root.addView(list, Ink.fill())
        show()
        return root
    }

    private fun current() = if (chatId == 0L) SoundPlayer.defaultSound(act) else SoundPlayer.chatSound(act, chatId)

    private fun show() {
        list.removeAllViews()
        val options = (if (chatId == 0L) emptyList() else listOf("")) + SoundPlayer.choices
        options.forEach { id ->
            val name = if (id.isEmpty()) str(R.string.sound_default_for, SoundPlayer.label(act, SoundPlayer.defaultSound(act)))
            else SoundPlayer.label(act, id)
            val mark = if (current() == id) "✓  " else "     "
            list.addView(listRow(mark + name, "") {
                if (chatId == 0L) SoundPlayer.setDefault(act, id) else SoundPlayer.setChatSound(act, chatId, id)
                SoundPlayer.play(act, id.ifEmpty { SoundPlayer.defaultSound(act) })
                show()
            }, LinearLayout.LayoutParams(-1, dp(48)))
        }
    }
}

// ---- New group ----

/** New group, as in Telegram: pick the members from the contacts, then name, and topics on or off. */
class NewGroupScreen(act: MainActivity) : Screen(act) {
    private var contacts: List<Person> = emptyList()
    val chosen = linkedSetOf<Long>()
    private lateinit var root: LinearLayout
    private lateinit var body: LinearLayout
    private var pager: Pager? = null
    private var nextButton: TextView? = null
    var step = 1
        private set

    override fun build(): View {
        root = Ink.column(act)
        Kit.backBar(act, root, str(R.string.new_group)) { act.back() }
        body = Ink.column(act).apply { setPadding(dp(8), dp(4), dp(8), 0) }
        root.addView(body, Ink.fill())
        nextButton = Ink.button(act, str(R.string.next_count, 0), Kit.BODY) { stepTwo() }
        root.addView(nextButton, LinearLayout.LayoutParams(-1, -2).apply { setMargins(dp(10), dp(4), dp(10), dp(2)) })
        pager = Pager(this, root) { showMembers() }
        body.addOnLayoutChangeListener { _, _, t, _, b, _, ot, _, ob -> if (b - t != ob - ot && step == 1) body.post { showMembers() } }
        act.async(this, { tg.contacts() }) { r -> contacts = r.getOrDefault(emptyList()); showMembers() }
        return root
    }

    override fun onBack(): Boolean {
        if (step == 2) { step = 1; rebuildStepOne(); return true }
        return false
    }

    private fun rebuildStepOne() {
        nextButton?.visibility = View.VISIBLE
        showMembers()
    }

    private fun showMembers() {
        if (step != 1 || body.height == 0) return
        val n = maxOf(1, (body.height - body.paddingTop) / dp(Kit.ROW_DP))
        body.removeAllViews()
        body.addView(Kit.small(act, str(R.string.pick_members)).apply { setPadding(dp(6), dp(2), 0, dp(2)) })
        val p = pager ?: return
        p.update(contacts.size, n - 1)
        contacts.drop(p.page * (n - 1)).take(n - 1).forEach { c ->
            val box = if (c.userId in chosen) "☑  " else "☐  "
            body.addView(listRow(box + c.name, c.subtitle) {
                if (!chosen.remove(c.userId)) chosen += c.userId
                nextButton?.text = str(R.string.next_count, chosen.size)
                showMembers()
            }, LinearLayout.LayoutParams(-1, dp(Kit.ROW_DP)))
        }
        nextButton?.text = str(R.string.next_count, chosen.size)
    }

    private fun stepTwo() {
        step = 2
        nextButton?.visibility = View.GONE
        body.removeAllViews()
        val inner = Ink.column(act).apply { setPadding(dp(6), dp(8), dp(6), 0) }
        body.addView(inner, Ink.full())
        val name = Ink.field(act, str(R.string.group_name)).apply { textSize = Kit.BODY }
        inner.addView(name, Ink.full())
        var topics = false
        inner.addView(Kit.text(act, str(R.string.group_topics), bold = true), Ink.full(act, 14))
        inner.addView(Kit.small(act, str(R.string.group_topics_info)).apply { maxLines = 3 }, Ink.full(act, 2))
        inner.addView(Ink.choice(act, listOf(str(R.string.no), str(R.string.yes)), 0) { topics = it == 1 }, Ink.full(act, 6))
        inner.addView(Ink.button(act, str(R.string.create_group), Kit.BODY) {
            val title = name.text.toString().trim()
            if (title.isEmpty()) { act.notice(str(R.string.group_name_missing)); return@button }
            act.hideKeyboard()
            val ids = chosen.toList()
            act.async(this, { tg.createGroup(title, ids, topics) }) { r ->
                r.onSuccess { chat -> act.back(); openChat(main, chat) }
                    .onFailure { act.notice(it.message ?: str(app.paperkit.R.string.paper_error)) }
            }
        }, Ink.full(act, 20))
    }
}

// ---- Topics ----

/**
 * A group with topics opens here, as in Telegram: the list of topics (newest first), "+" for a new one,
 * hold a topic to rename, close or delete it.
 */
class TopicsScreen(act: MainActivity, var chat: Chat) : Screen(act), app.paperchat.Live {
    var topics: List<Topic> = emptyList()
        private set
    private lateinit var list: LinearLayout
    private lateinit var pager: Pager

    override fun build(): View {
        val root = Ink.column(act)
        val bar = Kit.backBar(act, root, chat.title) { act.back() }
        bar.addView(Kit.primaryIcon(act, R.drawable.ic_plus, str(R.string.new_topic)) { act.push(TopicEditScreen(main, chat, null)) },
            LinearLayout.LayoutParams(dp(44), dp(44)).apply { marginEnd = dp(6) })
        bar.addView(Kit.tapIcon(act, R.drawable.ic_more, str(R.string.info)) {
            val id = chat.id
            act.push(ProfileScreen(main, { tg.profile(id) }, id))
        }, Kit.iconParams(act))
        list = Ink.column(act).apply { setPadding(dp(6), dp(4), dp(6), 0) }
        root.addView(list, Ink.fill())
        pager = Pager(this, root) { show() }
        list.addOnLayoutChangeListener { _, _, t, _, b, _, ot, _, ob -> if (b - t != ob - ot) list.post { show() } }
        return root
    }

    override fun onShow() = load()
    override fun onEvent(e: app.paperchat.data.Event) {
        if (e is app.paperchat.data.Event.MessagesChanged && e.chatId == chat.id) load()
    }

    private fun load() {
        val id = chat.id
        act.async(this, { tg.topics(id) }) { r ->
            r.onSuccess { t ->
                // Pinned first, then by last message, as in Telegram.
                topics = t.sortedWith(compareByDescending<Topic> { it.pinned }.thenByDescending { it.lastDate })
                show()
            }.onFailure { act.notice(it.message ?: str(app.paperkit.R.string.paper_error)) }
        }
    }

    private fun show() {
        if (list.height == 0) return
        val n = maxOf(1, (list.height - list.paddingTop) / dp(Kit.ROW_DP))
        list.removeAllViews()
        pager.update(topics.size, n)
        if (topics.isEmpty()) list.addView(Kit.text(act, str(R.string.no_topics)).apply { setPadding(dp(8), dp(16), 0, 0) })
        topics.drop(pager.page * n).take(n).forEach { t ->
            val marks = (if (t.closed) " 🔒" else "") + (if (t.pinned) " 📌" else "")
            val trailing = (if (t.unread > 0) "● ${t.unread}  " else "") + Dates.short(act, t.lastDate)
            list.addView(listRow("# " + t.name + marks, t.lastText, trailing,
                onLong = { if (chat.admin || t.mine) act.push(TopicEditScreen(main, chat, t)) }) {
                act.push(ChatScreen(main, chat, t))
            }, LinearLayout.LayoutParams(-1, dp(Kit.ROW_DP)))
        }
    }
}

/** New topic ([topic] null) or the menu of an existing one: rename, close or reopen, delete. */
class TopicEditScreen(act: MainActivity, private val chat: Chat, private val topic: Topic?) : Screen(act) {
    private var confirmDelete = false

    override fun build(): View {
        val root = Ink.column(act)
        Kit.backBar(act, root, topic?.name ?: str(R.string.new_topic)) { act.back() }
        val body = Ink.column(act).apply { setPadding(dp(14), dp(12), dp(14), dp(10)) }
        root.addView(body, Ink.fill())
        val name = Ink.field(act, str(R.string.topic_name)).apply { textSize = Kit.BODY; setText(topic?.name ?: "") }
        body.addView(name, Ink.full())
        body.addView(Ink.button(act, str(if (topic == null) R.string.create_topic else R.string.rename_topic), Kit.BODY) {
            val n = name.text.toString().trim()
            if (n.isEmpty()) return@button
            act.hideKeyboard()
            act.async(this, { if (topic == null) tg.createTopic(chat.id, n) else { tg.renameTopic(chat.id, topic.id, n); topic } }) { r ->
                r.onSuccess { t ->
                    act.back()
                    if (topic == null) act.push(ChatScreen(main, chat, t))
                }.onFailure { act.notice(it.message ?: str(app.paperkit.R.string.paper_error)) }
            }
        }, Ink.full(act, 10))
        if (topic != null) {
            body.addView(Ink.button(act, str(if (topic.closed) R.string.reopen_topic else R.string.close_topic), Kit.BODY) {
                act.async(this, { tg.closeTopic(chat.id, topic.id, !topic.closed) }) { r ->
                    r.onSuccess { act.back() }.onFailure { act.notice(it.message ?: str(app.paperkit.R.string.paper_error)) }
                }
            }, Ink.full(act, 24))
            if (!topic.general) {
                lateinit var del: TextView
                del = Ink.button(act, str(R.string.delete_topic), Kit.BODY) {
                    if (!confirmDelete) { confirmDelete = true; del.text = str(R.string.delete_topic_confirm); del.isSelected = true; return@button }
                    act.async(this, { tg.deleteTopic(chat.id, topic.id) }) { r ->
                        r.onSuccess { act.back() }.onFailure { act.notice(it.message ?: str(app.paperkit.R.string.paper_error)) }
                    }
                }
                body.addView(del, Ink.full(act, 10))
            }
        }
        return root
    }
}

// ---- First start ----

/**
 * The guide shown at the first start (and from Settings → Guide): what PaperChat is, how to use it on E Ink,
 * how to sign in, notifications, data. Pages with ‹ ›, "Inizia" on the last one.
 */
class OnboardingScreen(act: MainActivity, private val onDone: () -> Unit) : Screen(act) {
    private val pages = listOf(
        R.string.tour_1_title to R.string.tour_1_text,
        R.string.tour_2_title to R.string.tour_2_text,
        R.string.tour_3_title to R.string.tour_3_text,
        R.string.tour_4_title to R.string.tour_4_text,
        R.string.tour_5_title to R.string.tour_5_text,
    )
    var index = 0
        private set
    private lateinit var title: TextView
    private lateinit var text: TextView
    private lateinit var start: TextView
    private lateinit var pager: Pager

    override fun build(): View {
        val root = Ink.column(act)
        val bar = Kit.bar(act, root, str(R.string.app_name))
        bar.addView(android.widget.ImageView(act).apply { setImageResource(R.drawable.ic_launcher_foreground) },
            LinearLayout.LayoutParams(dp(52), dp(52)))
        val body = Ink.column(act).apply { setPadding(dp(16), dp(16), dp(16), dp(8)) }
        root.addView(body, Ink.fill())
        title = Kit.text(act, "", Kit.NAME, bold = true, lines = 2)
        text = Kit.text(act, "", Kit.BODY, lines = 14).apply { setLineSpacing(0f, 1.1f) }
        body.addView(title, Ink.full())
        body.addView(text, Ink.full(act, 12))
        body.addView(View(act), Ink.fill())
        start = Ink.button(act, str(R.string.start), Kit.BODY) { done() }
        body.addView(start, Ink.full())
        pager = Pager(this, root) { index = it; show() }
        show()
        return root
    }

    private fun show() {
        pager.update(pages.size, 1)
        title.text = str(pages[index].first)
        text.text = str(pages[index].second)
        start.visibility = if (index == pages.size - 1) View.VISIBLE else View.INVISIBLE
    }

    private fun done() {
        var seen by Prefs(act).bool("onboarded")
        seen = true
        onDone()
    }

    companion object {
        fun needed(act: MainActivity): Boolean {
            val seen by Prefs(act).bool("onboarded")
            return !seen
        }
    }
}
