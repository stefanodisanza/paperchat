package app.paperchat.ui

import android.graphics.Color
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import app.paperchat.Live
import app.paperchat.MainActivity
import app.paperchat.R
import app.paperchat.data.Chat
import app.paperchat.data.Event
import app.paperkit.Ink
import app.paperkit.Screen

/**
 * The chat list, as the Kompakt's Messages app: bold name, date on the right, one-line preview,
 * dashed lines between rows. Pages with ‹ › instead of scrolling.
 */
class ChatListScreen(act: MainActivity, val archive: Boolean = false) : Screen(act), Live {
    private val tg get() = (act as MainActivity).tg

    private lateinit var listArea: LinearLayout
    private lateinit var prev: TextView
    private lateinit var next: TextView
    private lateinit var pageLabel: TextView

    var page = 0
        private set
    var perPage = 0
        private set
    private var rowHeight = 0
    var total = 0
        private set
    private var complete = false
    private var stale = false
    private var archiveRow: TextView? = null

    override fun build(): View {
        val root = Ink.column(act)
        if (archive) Kit.backBar(act, root, str(R.string.archive_title)) { act.back() }
        else {
            val bar = Kit.bar(act, root, str(R.string.chats_title))
            // "+" in a black square, the main action as in the Kompakt's Messages app: new group.
            bar.addView(Kit.primaryIcon(act, R.drawable.ic_plus, str(R.string.new_chat)) { act.push(ContactsScreen(act as MainActivity, newChat = true)) },
                LinearLayout.LayoutParams(dp(44), dp(44)).apply { marginEnd = dp(6) })
            bar.addView(Kit.tapIcon(act, R.drawable.ic_more, str(R.string.settings)) { act.push(SettingsScreen(act as MainActivity)) },
                Kit.iconParams(act))
            // The archive, as the first row in Telegram (only when it has chats).
            archiveRow = Kit.text(act, "", Kit.SMALL, bold = true).apply {
                visibility = View.GONE
                setPadding(dp(14), dp(8), dp(14), dp(8))
                background = Kit.pressable(act, 0)
                setTextColor(Ink.colors)
                isClickable = true
                setOnClickListener { act.push(ChatListScreen(act as MainActivity, archive = true)) }
            }
            root.addView(archiveRow, Ink.full())
        }

        listArea = Ink.column(act)
        root.addView(listArea, Ink.fill())

        val footer = Ink.row(act).apply { setPadding(dp(6), dp(2), dp(6), dp(6)) }
        prev = Ink.button(act, str(app.paperkit.R.string.paper_prev), Ink.TITLE) { go(page - 1) }
            .apply { contentDescription = str(app.paperkit.R.string.paper_prev_desc) }
        next = Ink.button(act, str(app.paperkit.R.string.paper_next), Ink.TITLE) { go(page + 1) }
            .apply { contentDescription = str(app.paperkit.R.string.paper_next_desc) }
        pageLabel = Kit.text(act, "").apply { gravity = Gravity.CENTER }
        footer.addView(prev, Ink.cell(act, 3))
        footer.addView(pageLabel, Ink.cell(act, 3))
        footer.addView(next, Ink.cell(act, 3))
        root.addView(footer, Ink.full())
        if (!archive) tabs(root, Tab.CHATS)

        listArea.addOnLayoutChangeListener { _, _, top, _, bottom, _, oldTop, _, oldBottom ->
            val h = bottom - top
            if (h > 0 && h != oldBottom - oldTop) {
                // As many rows as fit at 56dp at least, then stretched to fill the page: no gap above the buttons.
                val n = (h / dp(MIN_ROW_DP)).coerceIn(2, 12)
                rowHeight = h / n
                if (n != perPage) {
                    val first = page * perPage
                    perPage = n
                    page = first / n
                }
                // Also when only the height changed (archive row shown or hidden): rows are re-sized.
                listArea.post { load() }
            }
        }
        updateFooter()
        return root
    }

    override fun onShow() {
        // Coming back from a chat: what was read or written there changes the list.
        stale = false
        load()
    }

    override fun onEvent(e: Event) {
        if (e is Event.ChatsChanged) load()
    }

    fun go(target: Int) {
        if (target < 0 || target == page || (target >= pages() && (complete || target > pages()))) return
        page = target
        act.turned()
        load()
    }

    private fun pages() = if (perPage > 0) maxOf(1, (total + perPage - 1) / perPage) else 1

    private fun load() {
        if (perPage == 0) return
        if (act.current !== this) { stale = true; return }
        val p = page
        val n = perPage
        act.async(this, { tg.chats(p * n, n, archive) to (if (archive) 0 else tg.archivedCount()) }) { r ->
            if (p != page || n != perPage) return@async
            r.onSuccess { (result, archived) ->
                archiveRow?.let { row ->
                    row.text = str(R.string.archive_row, archived)
                    val v = if (archived > 0) View.VISIBLE else View.GONE
                    if (row.visibility != v) row.visibility = v
                }
                total = result.total
                complete = result.complete
                if (result.chats.isEmpty() && p > 0) { page = pages() - 1; load(); return@async }
                show(result.chats)
                updateFooter()
            }.onFailure { message(str(app.paperkit.R.string.paper_error)) }
        }
    }

    private fun message(text: CharSequence) {
        listArea.removeAllViews()
        listArea.addView(Kit.text(act, text, lines = 6).apply { setPadding(dp(14), dp(16), dp(14), 0) }, Ink.full())
    }

    private fun show(chats: List<Chat>) {
        listArea.removeAllViews()
        if (chats.isEmpty()) { message(str(R.string.chats_empty)); return }
        chats.forEach { listArea.addView(rowView(it), LinearLayout.LayoutParams(-1, rowHeight)) }
    }

    private fun preview(c: Chat): String = when {
        c.lastText.isEmpty() -> ""
        c.lastOutgoing && c.kind != app.paperchat.data.ChatKind.SAVED && c.kind != app.paperchat.data.ChatKind.CHANNEL ->
            str(R.string.you_prefix, c.lastText)
        c.lastSender.isNotEmpty() -> str(R.string.sender_prefix, c.lastSender, c.lastText)
        else -> c.lastText
    }

    private fun rowView(c: Chat): View {
        val unread = c.unread > 0
        val cell = Ink.column(act)
        val content = Ink.column(act).apply {
            setPadding(dp(14), 0, dp(14), 0)
            gravity = Gravity.CENTER_VERTICAL
            background = Kit.pressable(act, 0)
            isClickable = true
            isFocusable = true
            contentDescription = c.title
            setOnClickListener { openChat(act as MainActivity, c) }
            // Long press: mute, sound, archive (Telegram's chat menu).
            setOnLongClickListener { act.push(ChatOptionsScreen(act as MainActivity, c.id)); true }
        }
        val top = Ink.row(act)
        val title = c.title + (if (c.mutedFor > 0) "  🔕" else "")
        top.addView(Kit.text(act, title, bold = true).apply { setTextColor(Ink.colors); isDuplicateParentStateEnabled = true },
            LinearLayout.LayoutParams(0, -2, 1f))
        val date = Dates.short(act, c.lastDate)
        top.addView(Kit.text(act, if (unread) "●  $date" else date, Kit.SMALL).bold(unread).apply {
            setTextColor(Ink.colors); isDuplicateParentStateEnabled = true
        }, LinearLayout.LayoutParams(-2, -2).apply { marginStart = dp(8) })
        content.addView(top, Ink.full())

        val bottom = Ink.row(act)
        bottom.addView(Kit.text(act, preview(c)).apply { setTextColor(Ink.colors); isDuplicateParentStateEnabled = true },
            LinearLayout.LayoutParams(0, -2, 1f))
        if (unread) {
            bottom.addView(Kit.text(act, if (c.unread > 99) "99+" else c.unread.toString(), Kit.SMALL, bold = true).apply {
                // Muted chats: outlined count instead of black, as Telegram's grey badge.
                setTextColor(if (c.mutedFor > 0) Color.BLACK else Color.WHITE)
                gravity = Gravity.CENTER
                minWidth = dp(24)
                setPadding(dp(6), dp(2), dp(6), dp(2))
                background = if (c.mutedFor > 0) Ink.box(act, Color.WHITE, 1.5f, 12) else Ink.box(act, Color.BLACK, 0, 12)
                contentDescription = str(R.string.unread_desc, c.unread)
            }, LinearLayout.LayoutParams(-2, -2).apply { marginStart = dp(8) })
        }
        content.addView(bottom, Ink.full(act, 5))

        cell.addView(content, Ink.fill())
        cell.addView(DashedLine(act), LinearLayout.LayoutParams(-1, dp(2)).apply { setMargins(dp(14), 0, dp(14), 0) })
        return cell
    }

    private fun updateFooter() {
        val pages = pages()
        // While the server still has older chats, show "1 / 3+" instead of a total that will grow.
        pageLabel.text = str(app.paperkit.R.string.paper_page, page + 1, pages) + if (complete) "" else "+"
        prev.isEnabled = page > 0
        next.isEnabled = page + 1 < pages || !complete
    }

    companion object {
        const val MIN_ROW_DP = 56
    }
}
