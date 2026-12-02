package app.paperchat.ui

import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.view.Gravity
import android.view.View
import android.webkit.MimeTypeMap
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.FileProvider
import app.paperchat.MainActivity
import app.paperchat.R
import app.paperchat.data.SharedItem
import app.paperchat.data.SharedKind
import app.paperkit.Dither
import app.paperkit.Images
import app.paperkit.Ink
import app.paperkit.Screen
import java.io.File
import java.util.Locale

/**
 * What was exchanged in a chat, as the tabs of Telegram's profile: photos and videos, files, links,
 * voice messages, music, GIFs. Pages with ‹ ›; photos as a grid of dithered previews.
 */
class SharedMediaScreen(act: MainActivity, private val resolveChat: () -> Long?) : Screen(act) {
    private val main get() = act as MainActivity
    private val tg get() = main.tg

    private var chatId = 0L
    var kind = SharedKind.PHOTOS
        private set
    private val items = mutableListOf<SharedItem>()
    private var nextFrom = 0L
    private var complete = false
    var page = 0
        private set
    private var counts = mutableMapOf<SharedKind, Int>()

    private val tabs = mutableMapOf<SharedKind, TextView>()
    private lateinit var area: LinearLayout
    private lateinit var prev: TextView
    private lateinit var next: TextView
    private lateinit var pageLabel: TextView

    override fun build(): View {
        val root = Ink.column(act)
        Kit.backBar(act, root, str(R.string.shared_title)) { act.back() }
        val tabBox = Ink.column(act).apply { setPadding(dp(6), dp(6), dp(6), 0) }
        SharedKind.entries.chunked(3).forEach { row ->
            val r = Ink.row(act)
            row.forEach { k ->
                val b = Ink.button(act, label(k), Kit.SMALL) { select(k) }.apply { minHeight = dp(44) }
                tabs[k] = b
                r.addView(b, Ink.cell(act, 2))
            }
            tabBox.addView(r, Ink.full())
        }
        root.addView(tabBox, Ink.full())
        area = Ink.column(act).apply { setPadding(dp(8), dp(6), dp(8), 0) }
        root.addView(area, Ink.fill())
        val footer = Ink.row(act).apply { setPadding(dp(6), dp(2), dp(6), dp(6)) }
        prev = Ink.button(act, "‹", Ink.TITLE) { go(page - 1) }.apply { contentDescription = str(app.paperkit.R.string.paper_prev_desc) }
        next = Ink.button(act, "›", Ink.TITLE) { go(page + 1) }.apply { contentDescription = str(app.paperkit.R.string.paper_next_desc) }
        pageLabel = Kit.text(act, "").apply { gravity = Gravity.CENTER }
        footer.addView(prev, Ink.cell(act, 3)); footer.addView(pageLabel, Ink.cell(act, 3)); footer.addView(next, Ink.cell(act, 3))
        root.addView(footer, Ink.full())
        area.addOnLayoutChangeListener { _, _, t, _, b, _, ot, _, ob -> if (b - t != ob - ot && b - t > 0) area.post { show() } }
        markTabs()

        act.async(this, {
            val id = resolveChat() ?: 0L
            id to SharedKind.entries.associateWith {
                when {
                    id == 0L -> 0
                    it == SharedKind.STARRED -> stars.list(id).size
                    else -> tg.sharedCount(id, it)
                }
            }
        }) { r -> r.getOrNull()?.takeIf { it.first != 0L }?.let { (id, c) ->
            chatId = id
            counts = c.toMutableMap()
            tabs.forEach { (k, b) -> b.text = label(k) }
            // Open on the first tab with something in it, as Telegram does.
            select(SharedKind.entries.firstOrNull { (counts[it] ?: 0) > 0 } ?: SharedKind.PHOTOS, force = true)
        } ?: run {
            area.removeAllViews()
            area.addView(Kit.text(act, str(app.paperkit.R.string.paper_error), lines = 3).apply { setPadding(dp(6), dp(16), 0, 0) })
        } }
        return root
    }

    private fun label(k: SharedKind): String {
        val name = str(when (k) {
            SharedKind.PHOTOS -> R.string.tab_photos
            SharedKind.FILES -> R.string.tab_files
            SharedKind.LINKS -> R.string.tab_links
            SharedKind.VOICE -> R.string.tab_voice
            SharedKind.MUSIC -> R.string.tab_music
            SharedKind.STARRED -> R.string.tab_starred
        })
        val n = counts[k] ?: return name
        return "$name $n"
    }

    private fun markTabs() = tabs.forEach { (k, b) -> b.isSelected = k == kind }

    fun select(k: SharedKind, force: Boolean = false) {
        if (k == kind && !force) return
        kind = k
        markTabs()
        items.clear(); nextFrom = 0; complete = false; page = 0; loading = false
        act.turned()
        loadMore { show() }
    }

    private var loading = false

    /** Fetches the next batch, then calls [then] once. Never calls back synchronously (no loops with [show]). */
    private fun loadMore(then: () -> Unit) {
        if (chatId == 0L || complete || loading) return
        if (kind == SharedKind.STARRED) {
            // Kept on the phone, all at once.
            items += stars.list(chatId).map { s ->
                SharedItem(s.messageId, s.date, SharedKind.STARRED, title = s.text, fileId = s.fileId,
                    subtitle = (if (s.outgoing) str(R.string.you) else s.sender.ifEmpty { "" }), url = s.media)
            }
            complete = true
            act.main.post(then)
            return
        }
        loading = true
        val k = kind
        act.async(this, { tg.shared(chatId, k, nextFrom, BATCH) }) { r ->
            loading = false
            if (k != kind) return@async
            r.onSuccess { p ->
                items += p.items
                nextFrom = p.nextFrom
                complete = p.nextFrom == 0L || p.items.isEmpty()
            }.onFailure { complete = true }
            then()
        }
    }

    private val grid get() = kind == SharedKind.PHOTOS
    private val stars by lazy { app.paperchat.data.Stars(act) }

    /** Items per page: 3 columns of squares for photos, rows for the rest. */
    private fun perPage(): Int {
        val w = area.width - area.paddingLeft - area.paddingRight
        val h = area.height - area.paddingTop - area.paddingBottom
        if (w <= 0 || h <= 0) return 0
        return if (grid) 3 * maxOf(1, h / (w / 3)) else maxOf(1, h / dp(Kit.ROW_DP))
    }

    fun go(target: Int) {
        val n = perPage()
        if (target < 0 || n == 0 || target == page) return
        if (target * n >= items.size) {
            if (complete || loading) return
            loadMore { if (target * n < items.size) { page = target; act.turned() }; show() }
            return
        }
        page = target
        act.turned()
        show()
    }

    private fun show() {
        val n = perPage()
        if (n == 0) return
        // The chat is still being looked up: the first batch arrives from select().
        if (chatId == 0L) {
            area.removeAllViews()
            area.addView(Kit.small(act, str(app.paperkit.R.string.paper_loading)).apply { setPadding(dp(6), dp(16), 0, 0) })
            return
        }
        // Fill the page before showing it, if more items are on the server.
        if ((page + 1) * n > items.size && !complete) {
            if (!loading) loadMore { show() }
            return
        }
        area.removeAllViews()
        val pageItems = items.drop(page * n).take(n)
        if (pageItems.isEmpty()) {
            area.addView(Kit.text(act, str(R.string.shared_empty)).apply { setPadding(dp(6), dp(16), 0, 0) })
        } else if (grid) {
            val side = (area.width - area.paddingLeft - area.paddingRight) / 3
            pageItems.chunked(3).forEach { row ->
                val r = Ink.row(act)
                row.forEach { r.addView(cell(it, side), LinearLayout.LayoutParams(side, side)) }
                area.addView(r, Ink.full())
            }
        } else {
            pageItems.forEach { area.addView(row(it), LinearLayout.LayoutParams(-1, dp(Kit.ROW_DP))) }
        }
        val pages = maxOf(1, (items.size + n - 1) / n)
        pageLabel.text = "${page + 1} / $pages" + if (complete) "" else "+"
        prev.isEnabled = page > 0
        next.isEnabled = (page + 1) * n < items.size || !complete
    }

    private fun cell(it: SharedItem, side: Int): View {
        val frame = FrameLayout(act).apply {
            setPadding(dp(2), dp(2), dp(2), dp(2))
            isClickable = true
            background = Kit.pressable(act, 0)
            contentDescription = if (it.video) str(R.string.video_label, SendPreviewScreen.duration(it.duration)) else str(R.string.tab_photos)
            setOnClickListener { _ -> open(it) }
        }
        val img = ImageView(act).apply { scaleType = ImageView.ScaleType.CENTER_CROP; setBackgroundColor(Color.WHITE) }
        frame.addView(img, FrameLayout.LayoutParams(-1, -1))
        if (it.video) frame.addView(Kit.text(act, "▶ " + SendPreviewScreen.duration(it.duration), Kit.SMALL, bold = true).apply {
            setTextColor(Color.WHITE); setBackgroundColor(Color.BLACK); setPadding(dp(4), dp(1), dp(4), dp(1))
        }, FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.START))
        val key = "img|${it.thumbFileId}|$side"
        MediaCache.cached(key)?.let { b -> img.setImageBitmap(b) } ?: act.async(this, { MediaCache.image(tg, it.thumbFileId, side) }) { r ->
            r.getOrNull()?.let { b -> img.setImageBitmap(b) }
        }
        return frame
    }

    private fun row(it: SharedItem): View {
        val (title, sub) = when (it.kind) {
            SharedKind.FILES -> ("📄 " + it.title) to (SendPreviewScreen.size(it.size) + " · " + Dates.short(act, it.date))
            SharedKind.LINKS -> ("🔗 " + it.title) to it.subtitle
            SharedKind.VOICE -> str(R.string.voice_label, SendPreviewScreen.duration(it.duration)) to (it.title + " · " + Dates.short(act, it.date))
            SharedKind.MUSIC -> ("♪ " + it.title) to (SendPreviewScreen.duration(it.duration) + " · " + Dates.short(act, it.date))
            SharedKind.STARRED -> ("★ " + it.title.replace('\n', ' ')) to
                listOf(it.subtitle, Dates.short(act, it.date)).filter { s -> s.isNotEmpty() }.joinToString(" · ")
            else -> it.title to ""
        }
        val cell = Ink.column(act)
        val content = Ink.column(act).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(6), 0, dp(6), 0)
            background = Kit.pressable(act, 0)
            isClickable = true
            contentDescription = title
            setOnClickListener { _ -> open(it) }
        }
        content.addView(Kit.text(act, title, bold = true).apply { setTextColor(Ink.colors); isDuplicateParentStateEnabled = true }, Ink.full())
        if (sub.isNotEmpty()) content.addView(Kit.small(act, sub).apply { setTextColor(Ink.colors); isDuplicateParentStateEnabled = true }, Ink.full(act, 3))
        cell.addView(content, Ink.fill())
        cell.addView(DashedLine(act), LinearLayout.LayoutParams(-1, dp(2)))
        return cell
    }

    private fun open(it: SharedItem) {
        when (it.kind) {
            SharedKind.LINKS -> {
                val url = if (it.url.contains("://")) it.url else "https://" + it.url
                runCatching { act.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }.onFailure { act.notice(str(R.string.no_app)) }
            }
            SharedKind.STARRED -> when (it.url) {
                // url holds the kind of media of the starred message
                "photo" -> act.push(PhotoScreen(main, it.fileId))
                "video" -> download(it.fileId) { p -> act.push(VideoScreen(main, str(R.string.tab_starred), p, false, save = true)) }
                "voice" -> download(it.fileId) { p -> runCatching { VoicePlayer.play(it.fileId, p) {} } }
                "file" -> download(it.fileId) { p -> openFile(main, p, it.title) }
                else -> act.push(app.paperkit.TextPagerScreen(act, str(R.string.tab_starred), it.title, Kit.BODY))
            }
            SharedKind.PHOTOS -> {
                if (it.video) download(it.fileId) { p -> act.push(VideoScreen(main, str(R.string.shared_title), p, false, save = true)) }
                else act.push(PhotoScreen(main, it.fileId))
            }
            SharedKind.VOICE -> download(it.fileId) { p ->
                if (VoicePlayer.playingFileId == it.fileId) VoicePlayer.stop() else runCatching { VoicePlayer.play(it.fileId, p) {} }
            }
            SharedKind.FILES, SharedKind.MUSIC -> download(it.fileId) { p -> openFile(main, p, it.title) }
        }
    }

    private fun download(fileId: Int, then: (String) -> Unit) {
        act.notice(str(R.string.opening))
        act.async(this, { tg.download(fileId) }) { r -> r.getOrNull()?.let(then) ?: act.notice(str(R.string.download_failed)) }
    }

    override fun onHide() = VoicePlayer.stop()

    companion object {
        const val BATCH = 60

        /** Opens a downloaded file with the app that handles it (PDF reader, music player…). */
        fun openFile(act: MainActivity, path: String, name: String) {
            runCatching {
                val uri = FileProvider.getUriForFile(act, MainActivity.FILES_AUTHORITY, File(path))
                val ext = name.substringAfterLast('.', File(path).extension).lowercase(Locale.ROOT)
                val type = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "*/*"
                act.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, type).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
            }.onFailure { act.notice(act.getString(R.string.no_app)) }
        }
    }
}

/** A photo on the whole page, dithered for the 16 grays of the screen. */
class PhotoScreen(act: MainActivity, private val fileId: Int, private val title: String = "") : Screen(act) {
    override fun build(): View {
        val root = Ink.column(act)
        val bar = Kit.backBar(act, root, title.ifEmpty { str(R.string.tab_photos) }) { act.back() }
        // Save to the phone's Gallery, as Telegram's "Salva nella galleria".
        bar.addView(Kit.tapIcon(act, R.drawable.ic_save, str(R.string.save_gallery)) { saveToPhone(act as MainActivity, this, fileId, Gallery.newName("jpg")) },
            Kit.iconParams(act))
        val img = ImageView(act).apply { scaleType = ImageView.ScaleType.FIT_CENTER }
        root.addView(img, Ink.fill())
        val side = maxOf(act.resources.displayMetrics.widthPixels, act.resources.displayMetrics.heightPixels)
        act.async(this, {
            (act as MainActivity).tg.download(fileId)?.let { p -> Images.decode(File(p).readBytes(), side)?.let { Dither.forInk(it) } }
        }) { r -> r.getOrNull()?.let { img.setImageBitmap(it) } ?: act.notice(str(R.string.download_failed)) }
        return root
    }
}
