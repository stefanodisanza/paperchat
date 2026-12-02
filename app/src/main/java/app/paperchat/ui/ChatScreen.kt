package app.paperchat.ui

import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.graphics.Color
import android.graphics.SurfaceTexture
import android.net.Uri
import android.provider.ContactsContract
import android.provider.MediaStore
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.MotionEvent
import android.view.TextureView
import android.view.View
import android.webkit.MimeTypeMap
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.FileProvider
import app.paperchat.Live
import app.paperchat.MainActivity
import app.paperchat.R
import app.paperchat.data.Chat
import app.paperchat.data.ChatKind
import app.paperchat.data.Event
import app.paperchat.data.Media
import app.paperchat.data.Message
import app.paperchat.data.Outgoing
import app.paperchat.data.Sending
import app.paperchat.data.Sponsored
import app.paperkit.Ink
import app.paperkit.Screen
import app.paperkit.TextPagerScreen
import java.io.File
import java.util.Locale

/**
 * A conversation as pages of bubbles: the newest page first, ▲ for older messages, ▼ back to newer ones.
 * Received bubbles have a thin outline on the left, sent ones a thick outline on the right,
 * with the time (and ✓ / ✓✓) below and "• 23 nov •" between days.
 *
 * Writing bar as in Telegram: paperclip (attachments), smiley (emoji and stickers), text, and a button
 * that sends text or, with an empty field, records: hold for a voice message, tap to switch to round video.
 */
class ChatScreen(act: MainActivity, chat: Chat, val topic: app.paperchat.data.Topic? = null) : Screen(act), Live {
    /** 0 for a normal chat; the forum topic otherwise (history, sending and pins stay inside it). */
    private val topicId get() = topic?.id ?: 0
    private val main get() = act as MainActivity
    private val tg get() = main.tg

    var chat: Chat = chat
        private set

    /** What a page is made of, newest first: sponsored messages (channels) then messages. */
    private sealed class Entry {
        data class Msg(val m: Message) : Entry()
        data class Ad(val s: Sponsored) : Entry()
    }

    private val messages = mutableListOf<Message>()
    private var ads: List<Sponsored> = emptyList()
    private var entries: List<Entry> = emptyList()
    private var complete = false
    private var loading = false

    /** starts[p] = index in [entries] of the newest entry on page p; the last one is on screen. */
    private val starts = mutableListOf(0)
    var shown = 0
        private set
    val pageIndex get() = starts.size - 1

    private lateinit var label: TextView
    private lateinit var name: TextView
    private lateinit var up: ImageView
    private lateinit var down: ImageView
    private lateinit var areaFrame: FrameLayout
    private lateinit var area: LinearLayout
    private lateinit var panelHost: FrameLayout
    private var field: EditText? = null
    private var action: ImageView? = null
    private var emojiButton: ImageView? = null
    private var attachButton: ImageView? = null
    private var recLabel: TextView? = null

    private lateinit var pinBar: LinearLayout
    private lateinit var pinLabel: TextView
    private lateinit var pinText: TextView
    private lateinit var pinLine: View
    var pinnedList: List<Message> = emptyList()
        private set
    private val stars by lazy { app.paperchat.data.Stars(act) }
    private var starred: Set<Long> = emptySet()

    /** The message whose menu is open (long press). */
    var selected: Message? = null
        private set

    /** The message the next one answers ("Rispondi"), null for a normal message. */
    var replyingTo: Message? = null
        private set
    private var writable = false
    private lateinit var replyBar: LinearLayout
    private lateinit var replyLabel: TextView
    private lateinit var replyText: TextView

    /** Which panel is open under the writing bar. */
    enum class Panel { NONE, EMOJI, ATTACH, ACTIONS }
    var panel = Panel.NONE
        private set
    private var emojiPanel: EmojiPanel? = null

    override fun build(): View {
        val root = Ink.column(act)

        val head = Ink.row(act).apply { setPadding(dp(4), dp(2), dp(4), dp(2)) }
        head.addView(Kit.tapIcon(act, R.drawable.ic_back, str(R.string.back)) { act.back() }, Kit.iconParams(act))
        // Name and status open the profile, as in Telegram.
        val titles = Ink.column(act).apply {
            background = Kit.pressable(act, 6)
            isClickable = true
            contentDescription = str(R.string.info)
            setPadding(dp(4), dp(2), dp(4), dp(2))
            setOnClickListener { openProfile() }
        }
        label = Kit.text(act, "", Kit.SMALL).apply { setTextColor(Ink.colors); isDuplicateParentStateEnabled = true }
        name = Kit.text(act, "", Kit.NAME, bold = true).apply {
            setTextColor(Ink.colors); isDuplicateParentStateEnabled = true
            // Long group names shrink a little before being cut with "…".
            setAutoSizeTextTypeUniformWithConfiguration(16, Kit.NAME.toInt(), 1, android.util.TypedValue.COMPLEX_UNIT_SP)
        }
        titles.addView(label, Ink.full())
        titles.addView(name, Ink.full(act, 1))
        head.addView(titles, LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = dp(2) })
        // Telegram call, for private chats (as the phone icon of the Kompakt's Messages app).
        if (chat.kind == ChatKind.PRIVATE && topic == null) head.addView(Kit.tapIcon(act, R.drawable.ic_call, str(R.string.call)) {
            act.async(this, { tg.profile(chat.id)?.userId ?: 0L }) { r -> r.getOrNull()?.takeIf { it != 0L }?.let { main.startCall(it) } }
        }, LinearLayout.LayoutParams(dp(44), dp(48)))
        up = Kit.tapIcon(act, R.drawable.ic_up, str(R.string.older)) { older() }
        down = Kit.tapIcon(act, R.drawable.ic_down, str(R.string.newer)) { newer() }
        head.addView(up, Kit.iconParams(act))
        head.addView(down, Kit.iconParams(act))
        root.addView(head, Ink.full())
        root.addView(Kit.thickLine(act), Kit.thickParams(act))

        // Pinned message bar, as in Telegram: the newest pinned message; tap for all of them.
        pinBar = Ink.column(act).apply {
            visibility = View.GONE
            setPadding(dp(14), dp(5), dp(14), dp(5))
            background = Kit.pressable(act, 0)
            isClickable = true
            contentDescription = str(R.string.pinned_title)
            setOnClickListener { act.push(PinnedScreen(main, chat, pinnedList)) }
        }
        pinLabel = Kit.text(act, "", Kit.SMALL, bold = true).apply { setTextColor(Ink.colors); isDuplicateParentStateEnabled = true }
        pinText = Kit.text(act, "", Kit.SMALL).apply { setTextColor(Ink.colors); isDuplicateParentStateEnabled = true }
        pinBar.addView(pinLabel, Ink.full())
        pinBar.addView(pinText, Ink.full(act, 1))
        root.addView(pinBar, Ink.full())
        pinLine = Ink.divider(act).apply { visibility = View.GONE }
        root.addView(pinLine, LinearLayout.LayoutParams(-1, dp(1)))

        areaFrame = FrameLayout(act)
        area = Ink.column(act).apply {
            gravity = Gravity.BOTTOM
            setPadding(dp(10), dp(4), dp(10), dp(6))
        }
        areaFrame.addView(area, FrameLayout.LayoutParams(-1, -1))
        root.addView(areaFrame, Ink.fill())
        root.addView(Kit.thickLine(act), Kit.thickParams(act))
        val closed = topic?.closed == true && !chat.admin
        writable = chat.canWrite && !closed
        // "Rispondi a …": the quoted message over the writing bar, with ✕ to drop it, as in Telegram.
        replyBar = Ink.row(act).apply { visibility = View.GONE; setPadding(dp(14), dp(4), dp(4), dp(4)) }
        val replyTexts = Ink.column(act)
        replyLabel = Kit.text(act, "", Kit.SMALL, bold = true)
        replyText = Kit.small(act, "")
        replyTexts.addView(replyLabel, Ink.full())
        replyTexts.addView(replyText, Ink.full())
        replyBar.addView(View(act).apply { setBackgroundColor(Color.BLACK) }, LinearLayout.LayoutParams(dp(3), -1).apply { marginEnd = dp(8) })
        replyBar.addView(replyTexts, LinearLayout.LayoutParams(0, -2, 1f))
        replyBar.addView(Kit.text(act, "✕", Kit.NAME).apply {
            gravity = Gravity.CENTER
            background = Kit.pressable(act, 6)
            isClickable = true
            contentDescription = str(R.string.reply_cancel)
            setOnClickListener { setReply(null) }
        }, LinearLayout.LayoutParams(dp(44), dp(44)))
        root.addView(replyBar, Ink.full())
        root.addView(if (writable) writingBar() else readOnlyBar(if (closed) str(R.string.topic_closed) else str(R.string.read_only)), Ink.full())
        panelHost = FrameLayout(act).apply { visibility = View.GONE }
        root.addView(panelHost, Ink.full())

        area.addOnLayoutChangeListener { _, l, t, r, b, ol, ot, or, ob ->
            if (r - l != or - ol || b - t != ob - ot) area.post { render() }
        }
        updateHeader()
        updateArrows()
        return root
    }

    private fun writingBar(): View {
        val bar = Ink.row(act).apply { setPadding(dp(2), dp(6), dp(8), dp(6)) }
        val attach = Kit.tapIcon(act, R.drawable.ic_attach, str(R.string.attach)) { toggle(Panel.ATTACH) }
        attachButton = attach
        bar.addView(attach, LinearLayout.LayoutParams(dp(44), dp(48)))
        val emoji = Kit.tapIcon(act, R.drawable.ic_emoji, str(R.string.emoji)) { toggle(Panel.EMOJI) }
        emojiButton = emoji
        bar.addView(emoji, LinearLayout.LayoutParams(dp(44), dp(48)))
        val f = EditText(act).apply {
            hint = str(R.string.write_hint)
            textSize = Kit.BODY
            setTextColor(Color.BLACK)
            setHintTextColor(Ink.HINT)
            background = null
            isCursorVisible = false
            maxLines = 4
            minHeight = dp(48)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES or InputType.TYPE_TEXT_FLAG_MULTI_LINE
            setPadding(dp(4), dp(6), dp(4), dp(6))
            // The keyboard and the emoji panel take the same place: opening one closes the other.
            setOnClickListener { if (panel != Panel.NONE) toggle(panel) }
            setOnFocusChangeListener { _, has -> if (has && panel != Panel.NONE) toggle(panel) }
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun afterTextChanged(s: Editable?) { updateAction() }
            })
        }
        field = f
        bar.addView(f, LinearLayout.LayoutParams(0, -2, 1f))
        recLabel = Kit.text(act, "").apply { visibility = View.GONE; setPadding(dp(4), 0, dp(4), 0) }
        bar.addView(recLabel, LinearLayout.LayoutParams(0, -2, 1f))

        // The square button with a thick outline, as on the Kompakt: send, or record.
        val a = Ink.iconButton(act, R.drawable.ic_send, str(R.string.send), 48, 2.2f) { onAction() }
            .apply { setPadding(dp(10), dp(10), dp(10), dp(10)) }
        action = a
        a.setOnTouchListener { v, e -> onActionTouch(v, e) }
        bar.addView(a, LinearLayout.LayoutParams(dp(48), dp(48)).apply { marginStart = dp(6) })
        updateAction()
        return bar
    }

    private fun readOnlyBar(text: String): View = Kit.small(act, text).apply {
        gravity = Gravity.CENTER
        minHeight = dp(44)
    }

    // ---- Life cycle and updates ----

    override fun onShow() {
        app.paperchat.notify.Notifier.visibleChat = chat.id
        app.paperchat.notify.Notifier.cancel(chat.id)
        tg.open(chat.id)
        loadNewest()
    }

    override fun onHide() {
        if (app.paperchat.notify.Notifier.visibleChat == chat.id) app.paperchat.notify.Notifier.visibleChat = 0
        tg.close(chat.id)
        StickerPlayer.stop()
        VoicePlayer.stop()
        if (recording != null) finishRecording(false)
    }

    override fun onBack(): Boolean {
        if (panel != Panel.NONE) { toggle(panel); return true }
        if (replyingTo != null) { setReply(null); return true }
        return false
    }

    override fun onEvent(e: Event) {
        if (e is Event.MessagesChanged && e.chatId == chat.id && pageIndex == 0 && recording == null) loadNewest()
    }

    private fun loadNewest() {
        val id = chat.id
        act.async(this, {
            val c = tg.chat(id)
            val list = tg.history(id, 0, BATCH, topicId)
            val sp = if (chat.kind == ChatKind.CHANNEL) tg.sponsored(id) else emptyList()
            pinnedList = tg.pinned(id, topicId)
            starred = stars.ids(id)
            Triple(c, list, sp)
        }) { r ->
            r.onSuccess { (c, list, sp) ->
                if (c != null) chat = c
                updatePinBar()
                messages.clear()
                messages += list
                ads = sp
                // Finished only when Telegram has nothing at all: a short answer can just mean a slow network.
                complete = list.isEmpty()
                rebuildEntries()
                starts.clear(); starts += 0
                updateHeader()
                render()
            }.onFailure { act.notice(str(app.paperkit.R.string.paper_error)) }
        }
    }

    private fun rebuildEntries() {
        entries = ads.map { Entry.Ad(it) } + messages.map { Entry.Msg(it) }
    }

    private fun openProfile() {
        val id = chat.id
        act.push(ProfileScreen(main, { tg.profile(id) }, id))
    }

    // ---- Paging ----

    fun older() {
        val next = starts.last() + shown
        if (next < entries.size) {
            starts += next
            act.turned()
            render()
            return
        }
        if (complete || loading || messages.isEmpty()) return
        loading = true
        val from = messages.last().id
        act.async(this, { tg.history(chat.id, from, BATCH, topicId) }) { r ->
            loading = false
            r.onSuccess { list ->
                complete = list.none { m -> messages.none { it.id == m.id } }
                messages += list.filter { m -> messages.none { it.id == m.id } }
                rebuildEntries()
                if (next < entries.size) { starts += next; act.turned() }
                render()
            }.onFailure { act.notice(str(app.paperkit.R.string.paper_error)) }
        }
    }

    fun newer() {
        if (starts.size <= 1) return
        starts.removeAt(starts.size - 1)
        act.turned()
        if (starts.size == 1) loadNewest() else render()
    }

    private fun updateArrows() {
        up.isEnabled = starts.last() + shown < entries.size || (!complete && messages.isNotEmpty())
        down.isEnabled = starts.size > 1
        up.alpha = if (up.isEnabled) 1f else 0.25f
        down.alpha = if (down.isEnabled) 1f else 0.25f
    }

    private fun updateHeader() {
        if (topic != null) {
            name.text = topic.name
            label.text = str(R.string.topic_label, chat.title)
            return
        }
        name.text = chat.title
        label.text = when (chat.kind) {
            ChatKind.PRIVATE -> chat.status.ifEmpty { str(R.string.kind_private) }
            ChatKind.GROUP -> if (chat.members > 0) str(R.string.kind_group, chat.members) else str(R.string.kind_private)
            ChatKind.CHANNEL -> if (chat.members > 0) str(R.string.kind_channel, chat.members) else str(R.string.kind_private)
            ChatKind.BOT -> str(R.string.kind_bot)
            ChatKind.SAVED -> str(R.string.kind_saved)
        }
    }

    /**
     * Fills the area from the bottom with as many entries as fit, starting at starts.last()
     * and going back in time. Each page is laid out once: no scrolling, one E Ink refresh.
     */
    private fun render() {
        val w = area.width - area.paddingLeft - area.paddingRight
        val h = area.height - area.paddingTop - area.paddingBottom
        if (w <= 0 || h <= 0) return
        StickerPlayer.stop()
        area.removeAllViews()
        shown = 0
        if (entries.isEmpty()) {
            area.addView(Kit.small(act, str(R.string.no_messages)).apply { gravity = Gravity.CENTER }, Ink.full())
            updateArrows()
            return
        }
        val start = starts.last()
        val wSpec = View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY)
        val hSpec = View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        fun height(v: View): Int {
            v.measure(wSpec, hSpec)
            val lp = v.layoutParams as? LinearLayout.LayoutParams
            return v.measuredHeight + (lp?.topMargin ?: 0) + (lp?.bottomMargin ?: 0)
        }

        val sepHeight = height(separator(0))
        // Bubble text never taller than one page: longer messages open in the reader.
        val lineH = Kit.bubble(act, "X", false, 1).lineHeight
        val maxLines = ((h - sepHeight - dp(60)) / lineH).coerceAtLeast(1)
        val maxImage = (h - sepHeight - dp(70)).coerceAtLeast(dp(80))

        val blocks = mutableListOf<View>()
        var used = 0
        var i = start
        while (i < entries.size) {
            val block = block(entries[i], w, maxLines, maxImage)
            val bh = height(block)
            // A day separator goes above this entry when the next older one is from another day
            // (or it is the top of the page): reserve room for the top one.
            val sameDayAsBelow = i > start && sameDay(entries[i], entries[i - 1])
            val extra = if (i == start || !sameDayAsBelow) sepHeight else 0
            if (blocks.isNotEmpty() && used + bh + extra > h) break
            used += bh + extra
            blocks += block
            i++
        }
        shown = blocks.size

        // Add in chronological order (oldest at the top), with day separators.
        for (k in shown - 1 downTo 0) {
            val e = entries[start + k]
            val older = if (k == shown - 1) null else entries[start + k + 1]
            if (older == null || !sameDay(e, older)) area.addView(separator(dateOf(e)))
            area.addView(blocks[k])
        }

        val ids = (start until start + shown).mapNotNull { (entries[it] as? Entry.Msg)?.m?.takeIf { m -> !m.outgoing }?.id }
        if (ids.isNotEmpty()) act.async(this, { tg.markRead(chat.id, ids) }) {}
        updateArrows()
    }

    private fun dateOf(e: Entry) = when (e) {
        is Entry.Msg -> e.m.date
        is Entry.Ad -> Dates.now() / 1000
    }

    private fun sameDay(a: Entry, b: Entry) = Dates.sameDay(dateOf(a), dateOf(b))

    private fun separator(date: Long): View = Kit.dateSeparator(act, Dates.day(act, date)).apply {
        layoutParams = LinearLayout.LayoutParams(-1, -2).apply { setMargins(0, dp(4), 0, dp(8)) }
    }

    private fun block(e: Entry, width: Int, maxLines: Int, maxImage: Int): View = when (e) {
        is Entry.Msg -> messageBlock(e.m, width, maxLines, maxImage)
        is Entry.Ad -> adBlock(e.s, width, maxLines)
    }

    // ---- Message blocks ----

    private fun messageBlock(m: Message, width: Int, maxLines: Int, maxImage: Int): View {
        val col = Ink.column(act).apply { gravity = if (m.outgoing) Gravity.END else Gravity.START }
        if (!m.outgoing && m.sender.isNotEmpty() && chat.kind == ChatKind.GROUP) {
            col.addView(Kit.text(act, m.sender, Kit.SMALL, bold = true).apply {
                if (m.senderId != 0L) {
                    setTextColor(Ink.colors)
                    background = Kit.pressable(act, 4)
                    isClickable = true
                    setPadding(dp(2), dp(1), dp(2), dp(1))
                    val uid = m.senderId
                    setOnClickListener { act.push(ProfileScreen(main, { tg.userProfile(uid) }, chat.id)) }
                }
            }, LinearLayout.LayoutParams(-2, -2).apply { bottomMargin = dp(3); marginStart = dp(2) })
        }
        val maxW = (width * 0.85f).toInt()
        // Stickers and images keep their fixed size: pages are measured before the pictures arrive.
        m.reply?.let { q -> col.addView(quoteView(q, m.outgoing, maxW), LinearLayout.LayoutParams(-2, -2).apply { bottomMargin = dp(2) }) }
        val body = content(m, maxW, maxLines, maxImage)
        // Long press: the message menu (star, pin, copy), as in Telegram.
        body.isLongClickable = true
        body.setOnLongClickListener { openActions(m); true }
        col.addView(body, body.layoutParams as? LinearLayout.LayoutParams ?: LinearLayout.LayoutParams(-2, -2))
        val status = when {
            !m.outgoing -> ""
            m.sending == Sending.PENDING -> "  …"
            m.sending == Sending.FAILED -> "  ! " + str(R.string.send_failed)
            m.read -> "  ✓✓"
            else -> "  ✓"
        }
        if (m.reactions.isNotEmpty()) col.addView(reactionsRow(m), LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(4) })
        val marks = (if (m.id in starred) "  ★" else "") + (if (m.pinned) "  📌" else "")
        col.addView(Kit.small(act, Dates.time(m.date) + status + marks), LinearLayout.LayoutParams(-2, -2).apply {
            topMargin = dp(3); marginStart = dp(2); marginEnd = dp(2)
        })
        col.layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(10) }
        return col
    }

    /** The quoted message over a reply: a bar on the side, who wrote it and the first line of the text. */
    private fun quoteView(q: app.paperchat.data.ReplyQuote, outgoing: Boolean, maxW: Int): View {
        val row = Ink.row(act).apply { setPadding(dp(4), dp(2), dp(4), dp(2)) }
        row.addView(View(act).apply { setBackgroundColor(Color.BLACK) }, LinearLayout.LayoutParams(dp(3), -1).apply { marginEnd = dp(6) })
        val col = Ink.column(act)
        if (q.sender.isNotEmpty()) col.addView(Kit.text(act, q.sender, Kit.SMALL, bold = true))
        col.addView(Kit.small(act, q.text.replace('\n', ' ')).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END })
        row.addView(col, LinearLayout.LayoutParams(-2, -2))
        row.minimumWidth = 0
        (col.getChildAt(col.childCount - 1) as TextView).maxWidth = maxW - dp(20)
        if (outgoing) row.gravity = Gravity.END
        return row
    }

    /** The bubble (or sticker, or round video) of a message. Sizes are fixed before loading, for paging. */
    private fun content(m: Message, maxW: Int, maxLines: Int, maxImage: Int): View {
        return when (val media = m.media) {
            null -> textBubble(m.text, m.outgoing, maxW, maxLines)
            is Media.Sticker -> stickerView(media)
            is Media.Photo -> imageBubble(m, media.fileId, media.width, media.height, media.caption, null, maxW, maxImage) {
                act.push(PhotoScreen(main, media.fileId, chat.title))
            }
            is Media.Video -> imageBubble(m, media.thumbFileId, media.width, media.height, media.caption,
                str(R.string.video_label, SendPreviewScreen.duration(media.duration)), maxW, maxImage) { playVideo(media.fileId, false) }
            is Media.VideoNote -> roundVideo(media)
            is Media.Voice -> {
                val d = SendPreviewScreen.duration(media.duration)
                textBubble(str(if (VoicePlayer.playingFileId == media.fileId) R.string.voice_playing else R.string.voice_label, d),
                    m.outgoing, maxW, 2).apply {
                    setOnClickListener { playVoice(this, media) }
                }
            }
            is Media.Document -> textBubble("📄 " + media.name + "\n" + SendPreviewScreen.size(media.size) +
                (if (media.caption.isNotBlank()) "\n" + media.caption else ""), m.outgoing, maxW, maxLines).apply {
                setOnClickListener { openDocument(media) }
            }
            is Media.Location -> textBubble(str(R.string.location_label, coord(media.latitude), coord(media.longitude)),
                m.outgoing, maxW, 3).apply {
                setOnClickListener {
                    val uri = Uri.parse("geo:${media.latitude},${media.longitude}?q=${media.latitude},${media.longitude}")
                    runCatching { act.startActivity(Intent(Intent.ACTION_VIEW, uri)) }.onFailure { act.notice(str(R.string.no_app)) }
                }
            }
            is Media.Contact -> textBubble("👤 " + media.name + "\n" + media.phone, m.outgoing, maxW, 3).apply {
                setOnClickListener {
                    if (media.userId != 0L) act.push(ProfileScreen(main, { tg.userProfile(media.userId) }, chat.id))
                    else if (media.phone.isNotEmpty()) act.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + media.phone)))
                }
            }
            is Media.Poll -> pollBubble(m, media, maxW)
        }
    }

    private fun textBubble(text: String, outgoing: Boolean, maxW: Int, maxLines: Int): TextView =
        Kit.bubble(act, text, outgoing, maxLines).apply {
            maxWidth = maxW
            isClickable = true
            setOnClickListener {
                val l = layout
                val cut = l != null && (0 until l.lineCount).any { l.getEllipsisCount(it) > 0 }
                if (cut) act.push(TextPagerScreen(act, chat.title, text, Kit.BODY))
            }
        }

    /** Bubble with a frame of known size (photo or video thumbnail), dithered when loaded. */
    private fun imageBubble(m: Message, fileId: Int, w: Int, h: Int, caption: String, overlay: String?, maxW: Int, maxImage: Int,
                            onTap: () -> Unit): View {
        val box = Ink.column(act).apply {
            background = Kit.bubbleBackground(act, m.outgoing)
            val p = dp(4)
            setPadding(p, p, p, p)
            isClickable = true
            setOnClickListener { onTap() }
        }
        val ratio = if (w > 0 && h > 0) h.toFloat() / w else 0.75f
        var iw = maxW - dp(8)
        var ih = (iw * ratio).toInt()
        if (ih > maxImage) { ih = maxImage; iw = (ih / ratio).toInt() }
        val img = ImageView(act).apply { scaleType = ImageView.ScaleType.CENTER_CROP; setBackgroundColor(Color.WHITE) }
        box.addView(img, LinearLayout.LayoutParams(iw, ih))
        if (overlay != null) box.addView(Kit.text(act, overlay, Kit.SMALL, bold = true).apply { setPadding(dp(6), dp(4), dp(6), 0) })
        if (caption.isNotBlank()) {
            box.addView(Kit.text(act, caption, Kit.BODY, lines = 4).apply { maxWidth = iw; setPadding(dp(6), dp(6), dp(6), dp(4)) },
                LinearLayout.LayoutParams(iw, -2))
        }
        load(img, "img|$fileId|${maxOf(iw, ih)}") { MediaCache.image(tg, fileId, maxOf(iw, ih)) }
        return box
    }

    private fun stickerView(media: Media.Sticker): View {
        val s = media.s
        val side = dp(130)
        val img = ImageView(act).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            contentDescription = str(R.string.sticker_desc, s.emoji)
            isClickable = true
        }
        val ratio = if (s.width > 0 && s.height > 0) s.height.toFloat() / s.width else 1f
        img.layoutParams = LinearLayout.LayoutParams(side, (side * ratio).toInt().coerceAtMost(side))
        load(img, "st|${s.fileId}|$side") { MediaCache.stickerStill(tg, s, side) }
        // Animated stickers play once when tapped, then stand still again (E Ink).
        img.setOnClickListener {
            val still = MediaCache.cached("st|${s.fileId}|$side") ?: return@setOnClickListener
            act.async(this, { tg.download(s.fileId) }) { r -> r.getOrNull()?.let { StickerPlayer.play(img, s, it, still) } }
        }
        return img
    }

    private fun roundVideo(media: Media.VideoNote): View {
        val box = Ink.column(act).apply { gravity = Gravity.CENTER_HORIZONTAL }
        val side = dp(150)
        val img = ImageView(act).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            background = Ink.box(act, Color.WHITE, 2, 75)
            round()
            isClickable = true
            contentDescription = str(R.string.record_video)
            setOnClickListener { playVideo(media.fileId, true) }
        }
        box.addView(img, LinearLayout.LayoutParams(side, side))
        box.addView(Kit.small(act, str(R.string.video_note_label, SendPreviewScreen.duration(media.duration))), LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(2) })
        if (media.thumbFileId != 0) load(img, "img|${media.thumbFileId}|$side") { MediaCache.image(tg, media.thumbFileId, side) }
        return box
    }

    private fun pollBubble(m: Message, p: Media.Poll, maxW: Int): View {
        val box = Ink.column(act).apply {
            background = Kit.bubbleBackground(act, m.outgoing)
            setPadding(dp(11), dp(9), dp(11), dp(9))
        }
        box.addView(Kit.text(act, "📊 " + p.question, Kit.BODY, bold = true, lines = 4).apply { maxWidth = maxW - dp(22) })
        val voted = p.options.any { it.chosen } || p.closed
        p.options.forEachIndexed { i, o ->
            val mark = if (o.chosen) "●" else "○"
            val line = if (voted) "$mark ${o.text}  ${o.percent}%" else "$mark ${o.text}"
            box.addView(Kit.text(act, line, Kit.BODY, lines = 2).apply {
                maxWidth = maxW - dp(22)
                setPadding(dp(2), dp(6), dp(2), dp(6))
                setTextColor(Ink.colors)
                if (!voted) {
                    background = Kit.pressable(act, 4)
                    isClickable = true
                    setOnClickListener { act.async(this@ChatScreen, { tg.vote(chat.id, m.id, i) }) { loadNewest() } }
                }
            })
        }
        box.addView(Kit.small(act, if (p.closed) str(R.string.poll_closed, p.total) else str(R.string.poll_votes, p.total)))
        return box
    }

    /** Loads a bitmap off the main thread (cached ones appear at once). */
    private fun load(img: ImageView, key: String, work: () -> android.graphics.Bitmap?) {
        MediaCache.cached(key)?.let { img.setImageBitmap(it); return }
        act.async(this, work) { r -> r.getOrNull()?.let { img.setImageBitmap(it) } }
    }

    private fun coord(v: Double) = String.format(Locale.getDefault(), "%.4f", v)

    private fun playVoice(view: TextView, media: Media.Voice) {
        val d = SendPreviewScreen.duration(media.duration)
        if (VoicePlayer.playingFileId == media.fileId) { VoicePlayer.stop(); return }
        act.async(this, { tg.download(media.fileId) }) { r ->
            val path = r.getOrNull() ?: return@async act.notice(str(R.string.download_failed))
            runCatching {
                VoicePlayer.play(media.fileId, path) { view.text = str(R.string.voice_label, d) }
                view.text = str(R.string.voice_playing, d)
            }.onFailure { act.notice(str(R.string.download_failed)) }
        }
    }

    private fun playVideo(fileId: Int, round: Boolean) {
        act.notice(str(R.string.opening))
        act.async(this, { tg.download(fileId) }) { r ->
            r.getOrNull()?.let { act.push(VideoScreen(main, chat.title, it, round, save = true)) } ?: act.notice(str(R.string.download_failed))
        }
    }

    private fun openDocument(d: Media.Document) {
        act.notice(str(R.string.opening))
        act.async(this, { tg.download(d.fileId) }) { r ->
            val path = r.getOrNull() ?: return@async act.notice(str(R.string.download_failed))
            runCatching {
                val uri = FileProvider.getUriForFile(act, MainActivity.FILES_AUTHORITY, File(path))
                val ext = d.name.substringAfterLast('.', "").lowercase(Locale.ROOT)
                val type = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "*/*"
                act.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, type).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
            }.onFailure { act.notice(str(R.string.no_app)) }
        }
    }

    private fun adBlock(s: Sponsored, width: Int, maxLines: Int): View {
        val col = Ink.column(act)
        col.addView(Kit.text(act, str(R.string.sponsored) + " · " + s.title, Kit.SMALL, bold = true),
            LinearLayout.LayoutParams(-2, -2).apply { bottomMargin = dp(3); marginStart = dp(4) })
        val text = if (s.button.isNotBlank()) s.text + "\n[" + s.button + "]" else s.text
        col.addView(Kit.bubble(act, text, false, maxLines).apply { maxWidth = (width * 0.85f).toInt() }, LinearLayout.LayoutParams(-2, -2))
        col.layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(10) }
        return col
    }

    private fun updatePinBar() {
        val top = pinnedList.firstOrNull()
        pinBar.visibility = if (top == null) View.GONE else View.VISIBLE
        pinLine.visibility = pinBar.visibility
        if (top == null) return
        pinLabel.text = if (pinnedList.size > 1) str(R.string.pinned_count, pinnedList.size) else str(R.string.pinned_label)
        pinText.text = top.text.replace('\n', ' ')
    }

    // ---- Message menu (long press): star, pin, copy ----

    private fun openActions(m: Message) {
        selected = m
        if (panel == Panel.ACTIONS) toggle(Panel.ACTIONS)
        toggle(Panel.ACTIONS)
    }

    /** Reactions under a bubble, as chips: "👍 2"; mine are inverted. Tap to add or remove mine. */
    private fun reactionsRow(m: Message): View {
        val row = Ink.row(act)
        m.reactions.take(6).forEach { r ->
            row.addView(Kit.text(act, if (r.count > 1) "${r.emoji} ${r.count}" else r.emoji, Kit.SMALL, bold = r.chosen).apply {
                setPadding(dp(7), dp(3), dp(7), dp(3))
                background = if (r.chosen) Ink.box(act, Color.BLACK, 1.5f, 12) else Ink.box(act, Color.WHITE, 1f, 12)
                setTextColor(if (r.chosen) Color.WHITE else Color.BLACK)
                isClickable = true
                contentDescription = "${r.emoji} ${r.count}"
                setOnClickListener { react(m, r.emoji, !r.chosen) }
            }, LinearLayout.LayoutParams(-2, -2).apply { marginEnd = dp(4) })
        }
        return row
    }

    private fun react(m: Message, emoji: String, add: Boolean) {
        act.async(this, { tg.react(chat.id, m.id, emoji, add) }) { r ->
            r.onSuccess { loadNewest() }.onFailure { act.notice(it.message ?: str(app.paperkit.R.string.paper_error)) }
        }
    }

    private fun actionsView(m: Message): View {
        val box = Ink.column(act).apply { setPadding(dp(6), dp(6), dp(6), dp(6)) }
        // Quick reactions, as the row on top of Telegram's message menu.
        val quick = Ink.row(act)
        fun fill(list: List<String>) {
            quick.removeAllViews()
            list.take(7).forEach { e ->
                val mine = m.reactions.any { it.emoji == e && it.chosen }
                quick.addView(Kit.text(act, e, 22f).apply {
                    gravity = Gravity.CENTER
                    background = if (mine) Ink.box(act, Color.BLACK, 1.5f, 8) else Kit.pressable(act, 8)
                    isClickable = true
                    contentDescription = str(R.string.react) + " " + e
                    setOnClickListener { toggle(Panel.ACTIONS); react(m, e, !mine) }
                }, LinearLayout.LayoutParams(0, dp(46), 1f))
            }
        }
        fill(listOf("👍", "❤️", "😂", "😮", "😢", "🙏", "🔥"))
        act.async(this, { tg.availableReactions(chat.id, m.id) }) { r -> r.getOrNull()?.takeIf { it.isNotEmpty() }?.let { fill(it) } }
        box.addView(quick, Ink.full())
        box.addView(Kit.small(act, m.text.replace('\n', ' ')).apply { setPadding(dp(4), dp(4), dp(4), dp(4)) }, Ink.full())
        val isStarred = m.id in starred
        // Two buttons per row: Rispondi, Inoltra, Copia, Preferito, Fissa, Salva (photos, videos, files), Chiudi.
        val buttons = mutableListOf<View>()
        if (writable && m.sending == Sending.SENT) buttons += Ink.button(act, str(R.string.reply), Kit.SMALL) { toggle(Panel.ACTIONS); setReply(m) }
        if (m.sending == Sending.SENT && m.media !is Media.Poll) buttons += Ink.button(act, str(R.string.forward), Kit.SMALL) {
            toggle(Panel.ACTIONS); forward(m)
        }
        buttons += Ink.button(act, str(R.string.copy), Kit.SMALL) {
            act.getSystemService(android.content.ClipboardManager::class.java)
                .setPrimaryClip(android.content.ClipData.newPlainText("PaperChat", m.text))
            act.notice(str(R.string.copied))
            toggle(Panel.ACTIONS)
        }
        buttons += Ink.button(act, str(if (isStarred) R.string.star_remove else R.string.star_add), Kit.SMALL) { star(m) }
        buttons += Ink.button(act, str(if (m.pinned) R.string.pin_remove else R.string.pin_add), Kit.SMALL) { pin(m) }
        savable(m)?.let { (fileId, name) -> buttons += Ink.button(act, str(R.string.save_media), Kit.SMALL) { toggle(Panel.ACTIONS); saveMedia(fileId, name) } }
        val close = Ink.button(act, str(R.string.close), Kit.SMALL) { toggle(Panel.ACTIONS) }
        buttons.chunked(2).forEach { pair ->
            val r = Ink.row(act)
            pair.forEach { r.addView(it, Ink.cell(act, 3)) }
            // With an odd number of actions "Chiudi" completes the last row; otherwise it gets a row of its own.
            if (pair.size == 1) r.addView(close, Ink.cell(act, 3))
            box.addView(r, Ink.full())
        }
        if (buttons.size % 2 == 0) box.addView(close, LinearLayout.LayoutParams(-1, -2).apply { val g = dp(3); setMargins(g, g, g, g) })
        return box
    }

    /** File and name to save for a message with a photo, video, round video or file; null for the others. */
    private fun savable(m: Message): Pair<Int, String>? = when (val media = m.media) {
        is Media.Photo -> media.fileId to Gallery.newName("jpg")
        is Media.Video -> media.fileId to Gallery.newName("mp4")
        is Media.VideoNote -> media.fileId to Gallery.newName("mp4")
        is Media.Document -> media.fileId to media.name
        else -> null
    }

    private fun saveMedia(fileId: Int, name: String) = saveToPhone(main, this, fileId, name)

    /** "Inoltra": pick a chat from the list (pages, as the chat list), then the message goes there. */
    private fun forward(m: Message) {
        val picker = ForwardPickerScreen(main) { target ->
            act.back()
            act.async(this, { tg.forward(chat.id, m.id, target.id) }) { r ->
                r.onSuccess { act.notice(str(R.string.forwarded_to, target.title)) }
                    .onFailure { act.notice(it.message ?: str(R.string.send_failed)) }
            }
        }
        act.push(picker)
    }

    fun setReply(m: Message?) {
        replyingTo = m
        if (!::replyBar.isInitialized) return
        replyBar.visibility = if (m == null) View.GONE else View.VISIBLE
        if (m == null) return
        val who = if (m.outgoing) str(R.string.you) else m.sender.ifEmpty { chat.title }
        replyLabel.text = str(R.string.reply_to, who)
        replyText.text = m.text.replace('\n', ' ')
        field?.requestFocus()
        area.post { render() }
    }

    private fun star(m: Message) {
        val now = stars.toggle(m)
        starred = stars.ids(chat.id)
        toggle(Panel.ACTIONS)
        act.notice(str(if (now) R.string.starred_added else R.string.starred_removed))
        render()
    }

    private fun pin(m: Message) {
        toggle(Panel.ACTIONS)
        act.async(this, { tg.pin(chat.id, m.id, !m.pinned) }) { r ->
            r.onSuccess { loadNewest() }.onFailure { act.notice(it.message ?: str(app.paperkit.R.string.paper_error)) }
        }
    }

    // ---- Panels: emoji and stickers, attachments ----

    fun toggle(p: Panel) {
        val opening = panel != p
        panelHost.removeAllViews()
        panel = if (opening) p else Panel.NONE
        if (panel == Panel.NONE) {
            panelHost.visibility = View.GONE
            emojiButton?.setImageResource(R.drawable.ic_emoji)
            emojiButton?.contentDescription = str(R.string.emoji)
            return
        }
        act.hideKeyboard()
        field?.clearFocus()
        when (panel) {
            Panel.EMOJI -> {
                val ep = emojiPanel ?: EmojiPanel(this, ::insert, ::backspace, ::sendSticker).also { emojiPanel = it }
                (ep.view.parent as? FrameLayout)?.removeView(ep.view)
                panelHost.addView(ep.view, FrameLayout.LayoutParams(-1, dp(EmojiPanel.HEIGHT_DP)))
                emojiButton?.setImageResource(R.drawable.ic_keyboard)
                emojiButton?.contentDescription = str(R.string.keyboard)
            }
            Panel.ACTIONS -> {
                val m = selected ?: return toggle(Panel.ACTIONS)
                panelHost.addView(actionsView(m), FrameLayout.LayoutParams(-1, -2))
                emojiButton?.setImageResource(R.drawable.ic_emoji)
                emojiButton?.contentDescription = str(R.string.emoji)
            }
            Panel.ATTACH -> {
                panelHost.addView(AttachPanel(this, ::attach).view, FrameLayout.LayoutParams(-1, -2))
                emojiButton?.setImageResource(R.drawable.ic_emoji)
                emojiButton?.contentDescription = str(R.string.emoji)
            }
            Panel.NONE -> Unit
        }
        panelHost.visibility = View.VISIBLE
    }

    val emoji: EmojiPanel? get() = emojiPanel

    private fun insert(e: String) {
        val f = field ?: return
        val at = f.selectionStart.coerceAtLeast(0)
        f.text.insert(at, e)
    }

    private fun backspace() {
        val f = field ?: return
        val end = f.selectionStart.coerceAtLeast(0)
        if (end == 0) return
        // Remove a whole emoji (they can be several code points).
        val text = f.text.toString()
        val it = java.text.BreakIterator.getCharacterInstance()
        it.setText(text)
        val start = it.preceding(end).coerceAtLeast(0)
        f.text.delete(start, end)
    }

    private fun sendSticker(s: app.paperchat.data.StickerInfo) = sendOut(Outgoing.Sticker(s))

    private fun sendOut(out: Outgoing) {
        if (starts.size > 1) { starts.clear(); starts += 0 }
        val replyId = replyingTo?.id ?: 0L
        setReply(null)
        act.async(this, { tg.send(chat.id, out, topicId, replyId) }) { r ->
            r.onSuccess { loadNewest() }.onFailure { act.notice(it.message ?: str(R.string.send_failed)) }
        }
    }

    private fun attach(kind: AttachPanel.Kind) {
        toggle(Panel.ATTACH)
        when (kind) {
            AttachPanel.Kind.GALLERY -> main.launch(Intent(Intent.ACTION_GET_CONTENT).setType("*/*")
                .putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("image/*", "video/*")).addCategory(Intent.CATEGORY_OPENABLE)) { data ->
                data?.data?.let { picked(it, data.type ?: act.contentResolver.getType(it)) }
            }
            AttachPanel.Kind.CAMERA -> main.withPermissions(Manifest.permission.CAMERA) { ok ->
                if (!ok) return@withPermissions
                val file = File(act.cacheDir, "photo-${System.currentTimeMillis()}.jpg")
                val uri = FileProvider.getUriForFile(act, MainActivity.FILES_AUTHORITY, file)
                main.launch(Intent(MediaStore.ACTION_IMAGE_CAPTURE).putExtra(MediaStore.EXTRA_OUTPUT, uri)
                    .addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION)) { photoReady(file) }
            }
            AttachPanel.Kind.FILE -> main.launch(Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*").addCategory(Intent.CATEGORY_OPENABLE)) { data ->
                val uri = data?.data ?: return@launch
                act.async(this, { main.copyToCache(uri) }) { r -> r.getOrNull()?.let {
                    act.push(SendPreviewScreen(main, chat, Outgoing.Document(it.absolutePath, ""), topicId))
                } }
            }
            AttachPanel.Kind.POLL -> act.push(PollScreen(main, chat, topicId))
            AttachPanel.Kind.LOCATION -> act.push(LocationScreen(main, chat, topicId))
            AttachPanel.Kind.CONTACT -> main.launch(Intent(Intent.ACTION_PICK, ContactsContract.CommonDataKinds.Phone.CONTENT_URI)) { data ->
                val uri = data?.data ?: return@launch
                act.contentResolver.query(uri, arrayOf(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                    ContactsContract.CommonDataKinds.Phone.NUMBER), null, null, null)?.use { c ->
                    if (c.moveToFirst()) {
                        val full = c.getString(0) ?: ""
                        val first = full.substringBefore(' ')
                        val last = full.substringAfter(' ', "")
                        act.push(SendPreviewScreen(main, chat, Outgoing.Contact(first, last, c.getString(1) ?: ""), topicId))
                    }
                }
            }
        }
    }

    private fun picked(uri: Uri, type: String?) {
        act.async(this, { main.copyToCache(uri) }) { r ->
            val f = r.getOrNull() ?: return@async act.notice(str(app.paperkit.R.string.paper_error))
            if (type?.startsWith("video") == true) {
                val (d, w, h) = SendPreviewScreen.videoInfo(f.absolutePath)
                act.push(SendPreviewScreen(main, chat, Outgoing.Video(f.absolutePath, d, w, h, ""), topicId))
            } else photoReady(f)
        }
    }

    private fun photoReady(f: File) {
        if (!f.exists() || f.length() == 0L) return
        val o = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
        android.graphics.BitmapFactory.decodeFile(f.absolutePath, o)
        act.push(SendPreviewScreen(main, chat, Outgoing.Photo(f.absolutePath, o.outWidth, o.outHeight, ""), topicId))
    }

    // ---- Send button and recording ----

    /** With an empty field the button records: voice or round video, like Telegram. */
    var videoMode: Boolean
        get() = videoNoteMode
        private set(v) { videoNoteMode = v }

    private val hasText get() = field?.text?.isNotBlank() == true

    private fun updateAction() {
        val a = action ?: return
        when {
            hasText -> { a.setImageResource(R.drawable.ic_send); a.contentDescription = str(R.string.send) }
            videoMode -> { a.setImageResource(R.drawable.ic_videonote); a.contentDescription = str(R.string.record_video) }
            else -> { a.setImageResource(R.drawable.ic_mic); a.contentDescription = str(R.string.record_voice) }
        }
    }

    /** Tap: sends the text, or switches between voice and round video. */
    private fun onAction() {
        if (hasText) { send(); return }
        videoMode = !videoMode
        updateAction()
        act.notice(str(if (videoMode) R.string.hold_video else R.string.hold_voice))
    }

    private var downX = 0f
    private var cancelled = false
    private val holdToRecord = Runnable { startRecording() }

    @SuppressLint("ClickableViewAccessibility")
    private fun onActionTouch(v: View, e: MotionEvent): Boolean {
        if (hasText) return false
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = e.rawX; cancelled = false; v.isPressed = true
                v.postDelayed(holdToRecord, HOLD_MS)
            }
            MotionEvent.ACTION_MOVE -> if (recording != null && e.rawX - downX < -dp(90)) {
                cancelled = true
                finishRecording(false)
                act.notice(str(R.string.rec_cancelled))
            }
            MotionEvent.ACTION_UP -> {
                v.isPressed = false
                v.removeCallbacks(holdToRecord)
                when {
                    recording != null -> finishRecording(true)
                    !cancelled -> v.performClick()
                }
            }
            MotionEvent.ACTION_CANCEL -> {
                v.isPressed = false
                v.removeCallbacks(holdToRecord)
                if (recording != null) finishRecording(false)
            }
        }
        return true
    }

    private var recording: Any? = null
    private var preview: TextureView? = null
    private val tick = object : Runnable {
        override fun run() {
            val secs = (recording as? VoiceRecorder)?.seconds ?: (recording as? VideoNoteRecorder)?.seconds ?: return
            recLabel?.text = str(R.string.recording, SendPreviewScreen.duration(secs))
            if (recording is VideoNoteRecorder && secs >= 59) { finishRecording(true); return }
            recLabel?.postDelayed(this, 1000)
        }
    }

    private fun startRecording() {
        val perms = if (videoMode) arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO)
        else arrayOf(Manifest.permission.RECORD_AUDIO)
        if (!perms.all { main.hasPermission(it) }) {
            // The system dialog takes the finger: the user records with the next press.
            main.withPermissions(*perms) {}
            return
        }
        VoicePlayer.stop()
        try {
            if (videoMode) startVideoNote() else recording = VoiceRecorder(act).apply { start() }
        } catch (e: Exception) {
            recording = null
            act.notice(str(R.string.rec_failed))
            return
        }
        field?.visibility = View.GONE
        attachButton?.visibility = View.GONE
        emojiButton?.visibility = View.GONE
        if (panel != Panel.NONE) toggle(panel)
        recLabel?.visibility = View.VISIBLE
        recLabel?.text = str(R.string.recording, "0:00")
        recLabel?.postDelayed(tick, 1000)
    }

    /** The round preview sits over the messages while recording. */
    private fun startVideoNote() {
        val side = dp(230)
        val tv = TextureView(act).apply { round() }
        preview = tv
        areaFrame.addView(tv, FrameLayout.LayoutParams(side, side, Gravity.CENTER))
        val rec = VideoNoteRecorder(act, tv)
        recording = rec
        tv.surfaceTextureListener = object : TextureView.SurfaceTextureListener {
            override fun onSurfaceTextureAvailable(s: SurfaceTexture, w: Int, h: Int) {
                if (recording !== rec) return
                rec.start { act.main.post { if (recording === rec) { finishRecording(false); act.notice(str(R.string.rec_failed)) } } }
            }
            override fun onSurfaceTextureSizeChanged(s: SurfaceTexture, w: Int, h: Int) {}
            override fun onSurfaceTextureDestroyed(s: SurfaceTexture) = true
            override fun onSurfaceTextureUpdated(s: SurfaceTexture) {}
        }
    }

    private fun finishRecording(send: Boolean) {
        val rec = recording ?: return
        recording = null
        recLabel?.removeCallbacks(tick)
        recLabel?.visibility = View.GONE
        field?.visibility = View.VISIBLE
        attachButton?.visibility = View.VISIBLE
        emojiButton?.visibility = View.VISIBLE
        preview?.let { areaFrame.removeView(it) }
        preview = null
        when (rec) {
            is VoiceRecorder -> {
                val secs = rec.seconds
                if (rec.stop(send)) sendOut(Outgoing.Voice(rec.file.absolutePath, maxOf(1, secs), rec.waveform()))
            }
            is VideoNoteRecorder -> {
                val secs = rec.seconds
                if (rec.stop(send)) {
                    // Telegram wants a square, upright video: cameras record rectangles, so crop it first.
                    act.async(this, {
                        val square = File(rec.file.parentFile, rec.file.nameWithoutExtension + "-square.mp4")
                        val ok = SquareVideo.crop(rec.file, square, SQUARE)
                        val video = if (ok) square else rec.file
                        Outgoing.VideoNote(video.absolutePath, maxOf(1, secs), if (ok) SQUARE else rec.length, rec.thumbnail(video))
                    }) { r -> r.getOrNull()?.let { sendOut(it) } ?: act.notice(str(R.string.rec_failed)) }
                }
            }
        }
    }

    // ---- Writing ----

    private fun send() {
        val f = field ?: return
        val text = f.text.toString().trim()
        if (text.isEmpty()) return
        f.setText("")
        if (starts.size > 1) { starts.clear(); starts += 0 }
        val reply = replyingTo
        setReply(null)
        act.async(this, { tg.send(chat.id, text, topicId, reply?.id ?: 0L) }) { r ->
            r.onSuccess { loadNewest() }.onFailure {
                f.setText(text)
                setReply(reply)
                act.notice(it.message ?: str(R.string.send_failed))
            }
        }
    }

    companion object {
        const val BATCH = 40
        const val HOLD_MS = 300L
        /** Side of round video messages, as Telegram's apps record them. */
        const val SQUARE = 384
        /** Remembered while the app runs, as in Telegram. */
        private var videoNoteMode = false
    }
}

/** Downloads a received file and copies it to the phone's Gallery (or Download), telling the user where. */
fun saveToPhone(main: MainActivity, owner: app.paperkit.Screen, fileId: Int, name: String) {
    main.notice(main.getString(R.string.opening))
    main.async(owner, {
        val path = main.tg.download(fileId) ?: error("download")
        Gallery.save(main, path, name)
    }) { r ->
        r.onSuccess { main.notice(main.getString(if (it == Gallery.Kind.FILE) R.string.saved_file else R.string.saved_media)) }
            .onFailure { main.notice(main.getString(R.string.save_failed)) }
    }
}

/** The chats to forward a message to, in pages with ‹ ›, as the contacts list. Channels one cannot write in are marked. */
class ForwardPickerScreen(act: MainActivity, private val pick: (Chat) -> Unit) : Screen(act) {
    private val main get() = act as MainActivity
    private var chats: List<Chat> = emptyList()
    private lateinit var list: LinearLayout
    private lateinit var label: TextView
    private lateinit var prev: TextView
    private lateinit var next: TextView
    var page = 0
        private set

    override fun build(): View {
        val root = Ink.column(act)
        Kit.backBar(act, root, str(R.string.forward_to)) { act.back() }
        list = Ink.column(act).apply { setPadding(dp(6), dp(4), dp(6), 0) }
        root.addView(list, Ink.fill())
        val footer = Ink.row(act).apply { setPadding(dp(6), dp(2), dp(6), dp(4)) }
        prev = Ink.button(act, "‹", Ink.TITLE) { if (page > 0) { page--; act.turned(); show() } }
            .apply { contentDescription = str(app.paperkit.R.string.paper_prev_desc) }
        next = Ink.button(act, "›", Ink.TITLE) { if ((page + 1) * perPage() < chats.size) { page++; act.turned(); show() } }
            .apply { contentDescription = str(app.paperkit.R.string.paper_next_desc) }
        label = Kit.text(act, "").apply { gravity = Gravity.CENTER }
        footer.addView(prev, Ink.cell(act, 3)); footer.addView(label, Ink.cell(act, 3)); footer.addView(next, Ink.cell(act, 3))
        root.addView(footer, Ink.full())
        list.addOnLayoutChangeListener { _, _, t, _, b, _, ot, _, ob -> if (b - t != ob - ot) list.post { show() } }
        act.async(this, { main.tg.chats(0, 200).chats }) { r -> chats = r.getOrDefault(emptyList()); show() }
        return root
    }

    private fun perPage() = maxOf(1, (list.height - list.paddingTop) / dp(Kit.ROW_DP))

    private fun show() {
        if (list.height == 0) return
        val n = perPage()
        list.removeAllViews()
        chats.drop(page * n).take(n).forEach { c ->
            list.addView(listRow(c.title, if (c.canWrite) "" else str(R.string.read_only)) {
                if (c.canWrite) pick(c) else act.notice(str(R.string.read_only))
            }, LinearLayout.LayoutParams(-1, dp(Kit.ROW_DP)))
        }
        val pages = maxOf(1, (chats.size + n - 1) / n)
        label.text = "${page + 1} / $pages"
        prev.isEnabled = page > 0
        next.isEnabled = page + 1 < pages
    }
}
