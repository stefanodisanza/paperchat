package app.paperchat.ui

import android.annotation.SuppressLint
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Outline
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewOutlineProvider
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.VideoView
import app.paperchat.MainActivity
import app.paperchat.R
import app.paperchat.data.Chat
import app.paperchat.data.ChatKind
import app.paperchat.data.Outgoing
import app.paperchat.data.Profile
import app.paperkit.Images
import app.paperkit.Dither
import app.paperkit.Ink
import app.paperkit.Screen
import java.io.File
import java.util.Locale

private val Screen.main get() = act as MainActivity
private val Screen.tg get() = main.tg

/** Circle clip for profile photos and round video messages. */
fun View.round() {
    outlineProvider = object : ViewOutlineProvider() {
        override fun getOutline(view: View, outline: Outline) = outline.setOval(0, 0, view.width, view.height)
    }
    clipToOutline = true
}

/** Label in small gray, value below in body size: the rows of the profile. */
private fun Screen.infoRow(parent: LinearLayout, label: String, value: String, onClick: (() -> Unit)? = null) {
    if (value.isBlank()) return
    val row = Ink.column(act).apply {
        setPadding(Ink.dp(act, 14), Ink.dp(act, 6), Ink.dp(act, 14), Ink.dp(act, 6))
        if (onClick != null) {
            background = Kit.pressable(act, 0)
            isClickable = true
            contentDescription = label
            setOnClickListener { onClick() }
        }
    }
    row.addView(Kit.small(act, label).apply { setTextColor(Ink.colors); isDuplicateParentStateEnabled = true }, Ink.full())
    row.addView(Kit.text(act, value, lines = 4).apply { setTextColor(Ink.colors); isDuplicateParentStateEnabled = true }, Ink.full(act, 2))
    parent.addView(row, Ink.full())
    parent.addView(DashedLine(act), LinearLayout.LayoutParams(-1, Ink.dp(act, 2)).apply { setMargins(Ink.dp(act, 14), 0, Ink.dp(act, 14), 0) })
}

/**
 * Profile, as in Telegram: photo, name, status, then phone, username, bio, birthday, link.
 * For a person seen in a group, "Invia messaggio" opens the private chat.
 */
class ProfileScreen(act: MainActivity, private val load: () -> Profile?, private val fromChatId: Long = 0) : Screen(act) {
    var profile: Profile? = null
        private set
    private lateinit var body: LinearLayout

    override fun build(): View {
        val root = Ink.column(act)
        Kit.backBar(act, root, str(R.string.info)) { act.back() }
        body = Ink.column(act)
        root.addView(body, Ink.fill())
        body.addView(Kit.small(act, str(app.paperkit.R.string.paper_loading)).apply { setPadding(dp(14), dp(14), 0, 0) })
        act.async(this, load) { r -> r.getOrNull()?.let { show(it) } ?: run {
            body.removeAllViews(); body.addView(Kit.text(act, str(app.paperkit.R.string.paper_error), lines = 3))
        } }
        return root
    }

    private fun show(p: Profile) {
        profile = p
        body.removeAllViews()
        val head = Ink.row(act).apply { setPadding(dp(14), dp(14), dp(14), dp(10)) }
        val photo = ImageView(act).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            background = Ink.box(act, android.graphics.Color.WHITE, 1.5f, 40)
            round()
        }
        head.addView(photo, LinearLayout.LayoutParams(dp(76), dp(76)))
        val names = Ink.column(act)
        names.addView(Kit.text(act, p.title, Kit.NAME, bold = true, lines = 2), Ink.full())
        names.addView(Kit.small(act, p.subtitle), Ink.full(act, 4))
        head.addView(names, LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = dp(14) })
        body.addView(head, Ink.full())
        body.addView(Kit.thickLine(act), LinearLayout.LayoutParams(-1, dp(1.5f)))
        if (p.photoFileId != 0) {
            val side = dp(76)
            act.async(this, { MediaCache.image(tg, p.photoFileId, side) }) { r -> r.getOrNull()?.let { photo.setImageBitmap(it) } }
        }

        // Actions right under the name, as in Telegram: always visible, even with a long bio.
        val actions = Ink.row(act).apply { setPadding(dp(10), dp(6), dp(10), dp(4)) }
        if (p.userId != 0L && p.kind != ChatKind.SAVED && (p.chatId == 0L || p.chatId != fromChatId)) {
            actions.addView(Ink.button(act, str(R.string.message_short), Kit.BODY) {
                act.async(this, { tg.privateChat(p.userId) }) { r -> r.getOrNull()?.let { openChat(main, it) } }
            }, Ink.cell(act, 4))
        }
        // "Chiama" is a Telegram call, as in Telegram (the phone number row still opens the dialer).
        if (p.userId != 0L && p.kind == ChatKind.PRIVATE) {
            actions.addView(Ink.button(act, str(R.string.call), Kit.BODY) { main.startCall(p.userId) }, Ink.cell(act, 4))
        }
        // Photos, files, links, voice messages, music and GIFs exchanged: Telegram's profile tabs.
        actions.addView(Ink.button(act, str(R.string.shared_media), Kit.BODY) {
            val chatId = p.chatId
            val userId = p.userId
            act.push(SharedMediaScreen(main, { if (chatId != 0L) chatId else tg.privateChat(userId)?.id }))
        }, Ink.cell(act, 4))
        body.addView(actions, Ink.full())
        // Mute, sound, archive: Telegram's "Notifications" row.
        if (p.chatId != 0L) infoRow(body, str(R.string.notify_title), str(R.string.chat_options) + "  ›") {
            act.push(ChatOptionsScreen(main, p.chatId))
        }
        // Groups: an administrator can turn topics on or off.
        if (p.kind == ChatKind.GROUP && p.admin) infoRow(body, str(R.string.group_topics),
            str(if (p.forum) R.string.topics_on else R.string.topics_off)) {
            val chatId = p.chatId
            act.async(this, { tg.setTopics(chatId, !p.forum) }) { r ->
                r.onSuccess { c -> if (c != null) act.replace(ProfileScreen(main, { tg.profile(c.id) }, c.id)) }
                    .onFailure { act.notice(it.message ?: str(app.paperkit.R.string.paper_error)) }
            }
        }
        infoRow(body, str(R.string.phone), p.phone) {
            act.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + p.phone.replace(" ", ""))))
        }
        infoRow(body, str(R.string.username), p.username)
        infoRow(body, str(if (p.kind == ChatKind.GROUP || p.kind == ChatKind.CHANNEL) R.string.description else R.string.bio), p.bio)
        infoRow(body, str(R.string.birthday), p.birthday)
        // "t.me/name" only repeats the username: shown for groups and channels without one.
        if (p.username.isEmpty()) infoRow(body, str(R.string.link), p.link)
        if (p.commonGroups > 0) infoRow(body, str(R.string.common_groups), p.commonGroups.toString())

    }
}

/** New poll: question, options one per line, anonymous and multiple answers, as in Telegram. */
class PollScreen(act: MainActivity, private val chat: Chat, private val topicId: Int = 0) : Screen(act) {
    private lateinit var question: EditText
    private lateinit var options: EditText
    private var anonymous = true
    private var multiple = false

    override fun build(): View {
        val root = Ink.column(act)
        Kit.backBar(act, root, str(R.string.poll_title)) { act.back() }
        val body = Ink.column(act).apply { setPadding(dp(14), dp(10), dp(14), dp(10)) }
        root.addView(body, Ink.fill())
        question = Ink.field(act, str(R.string.poll_question)).apply { textSize = Kit.BODY }
        body.addView(question, Ink.full())
        options = Ink.field(act, str(R.string.poll_options)).apply {
            textSize = Kit.BODY
            isSingleLine = false
            maxLines = 6
            minLines = 4
            gravity = Gravity.TOP
            setPadding(dp(10), dp(8), dp(10), dp(8))
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
        }
        body.addView(options, Ink.full(act, 10))
        body.addView(Kit.text(act, str(R.string.poll_anonymous)), Ink.full(act, 12))
        body.addView(Ink.choice(act, listOf(str(R.string.yes), str(R.string.no)), 0) { anonymous = it == 0 }, Ink.full())
        body.addView(Kit.text(act, str(R.string.poll_multiple)), Ink.full(act, 8))
        body.addView(Ink.choice(act, listOf(str(R.string.no), str(R.string.yes)), 0) { multiple = it == 1 }, Ink.full())
        body.addView(View(act), Ink.fill())
        body.addView(Ink.button(act, str(R.string.poll_create), Kit.BODY) { create() }, Ink.full())
        return root
    }

    private fun create() {
        val q = question.text.toString().trim()
        val opts = options.text.toString().lines().map { it.trim() }.filter { it.isNotEmpty() }
        if (q.isEmpty() || opts.size !in 2..10) { act.notice(str(R.string.poll_invalid)); return }
        act.hideKeyboard()
        act.async(this, { tg.send(chat.id, Outgoing.Poll(q, opts, anonymous, multiple), topicId) }) { r ->
            r.onSuccess { act.back() }.onFailure { act.notice(it.message ?: str(R.string.send_failed)) }
        }
    }
}

/** Sends the current position (no map: it would be a big gray image on E Ink). */
class LocationScreen(act: MainActivity, private val chat: Chat, private val topicId: Int = 0) : Screen(act), LocationListener {
    private lateinit var status: TextView
    private lateinit var send: TextView
    private var best: Location? = null
    private val lm by lazy { act.getSystemService(LocationManager::class.java) }

    override fun build(): View {
        val root = Ink.column(act)
        Kit.backBar(act, root, str(R.string.attach_location)) { act.back() }
        val body = Ink.column(act).apply { setPadding(dp(14), dp(14), dp(14), dp(10)) }
        root.addView(body, Ink.fill())
        status = Kit.text(act, str(R.string.location_searching), lines = 4)
        body.addView(status, Ink.full())
        body.addView(View(act), Ink.fill())
        send = Ink.button(act, str(R.string.location_send), Kit.BODY) { sendIt() }.apply { isEnabled = false }
        body.addView(send, Ink.full())
        return root
    }

    @SuppressLint("MissingPermission")
    override fun onShow() {
        main.withPermissions(android.Manifest.permission.ACCESS_FINE_LOCATION, android.Manifest.permission.ACCESS_COARSE_LOCATION) { ok ->
            if (!ok) { status.text = str(R.string.location_off); return@withPermissions }
            val providers = lm.getProviders(true)
            if (providers.isEmpty()) { status.text = str(R.string.location_off); return@withPermissions }
            providers.mapNotNull { lm.getLastKnownLocation(it) }.maxByOrNull { it.time }?.let { onLocationChanged(it) }
            providers.forEach { lm.requestLocationUpdates(it, 2000L, 0f, this) }
        }
    }

    override fun onHide() { runCatching { lm.removeUpdates(this) } }

    override fun onLocationChanged(location: Location) {
        val b = best
        if (b != null && location.accuracy > b.accuracy && location.time - b.time < 30_000) return
        best = location
        status.text = str(R.string.location_found, fmt(location.latitude), fmt(location.longitude), location.accuracy.toInt())
        send.isEnabled = true
    }

    @Deprecated("Deprecated in Java")
    override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
    override fun onProviderEnabled(provider: String) {}
    override fun onProviderDisabled(provider: String) {}

    private fun fmt(v: Double) = String.format(Locale.getDefault(), "%.5f", v)

    private fun sendIt() {
        val l = best ?: return
        send.isEnabled = false
        act.async(this, { tg.send(chat.id, Outgoing.Location(l.latitude, l.longitude, l.accuracy.toDouble()), topicId) }) { r ->
            r.onSuccess { act.back() }.onFailure { send.isEnabled = true; act.notice(it.message ?: str(R.string.send_failed)) }
        }
    }
}

/**
 * What Telegram shows before sending a photo, video, file or contact: a preview, a caption field and "Invia".
 */
class SendPreviewScreen(act: MainActivity, private val chat: Chat, private val item: Outgoing, private val topicId: Int = 0) : Screen(act) {
    private var caption: EditText? = null

    override fun build(): View {
        val root = Ink.column(act)
        Kit.backBar(act, root, str(R.string.send_to, chat.title)) { act.back() }
        val body = Ink.column(act).apply { setPadding(dp(14), dp(12), dp(14), dp(10)); gravity = Gravity.CENTER_HORIZONTAL }
        root.addView(body, Ink.fill())
        when (item) {
            is Outgoing.Photo, is Outgoing.Video -> {
                val img = ImageView(act).apply { scaleType = ImageView.ScaleType.FIT_CENTER }
                body.addView(img, LinearLayout.LayoutParams(-1, 0, 1f))
                val path = if (item is Outgoing.Photo) item.path else (item as Outgoing.Video).path
                val side = dp(300)
                act.async(this, {
                    val raw = if (item is Outgoing.Photo) Images.decode(File(path).readBytes(), side) else MediaCache.videoFrame(path, 0, side)
                    raw?.let { Dither.forInk(it) }
                }) { r -> r.getOrNull()?.let { img.setImageBitmap(it) } }
                if (item is Outgoing.Video) body.addView(Kit.text(act, str(R.string.video_label, duration(item.duration))), Ink.full(act, 6))
            }
            is Outgoing.Document -> {
                val f = File(item.path)
                body.addView(Kit.text(act, "📄 " + f.name, bold = true, lines = 3), Ink.full(act, 20))
                body.addView(Kit.small(act, size(f.length())), Ink.full(act, 6))
                body.addView(View(act), Ink.fill())
            }
            is Outgoing.Contact -> {
                body.addView(Kit.text(act, "👤 " + listOf(item.firstName, item.lastName).joinToString(" ").trim(), Kit.NAME, bold = true, lines = 2), Ink.full(act, 20))
                body.addView(Kit.text(act, item.phone), Ink.full(act, 8))
                body.addView(View(act), Ink.fill())
            }
            else -> body.addView(View(act), Ink.fill())
        }
        if (item !is Outgoing.Contact) {
            caption = Ink.field(act, str(R.string.caption_hint)).apply { textSize = Kit.BODY }
            body.addView(caption, Ink.full(act, 10))
        }
        val send = Ink.button(act, str(R.string.send), Kit.BODY) { sendIt() }
        body.addView(send, Ink.full(act, 10))
        return root
    }

    private fun sendIt() {
        val c = caption?.text?.toString()?.trim() ?: ""
        val out = when (item) {
            is Outgoing.Photo -> item.copy(caption = c)
            is Outgoing.Video -> item.copy(caption = c)
            is Outgoing.Document -> item.copy(caption = c)
            else -> item
        }
        act.hideKeyboard()
        act.async(this, { tg.send(chat.id, out, topicId) }) { r ->
            r.onSuccess { act.back() }.onFailure { act.notice(it.message ?: str(R.string.send_failed)) }
        }
    }

    companion object {
        fun duration(s: Int) = String.format(Locale.ROOT, "%d:%02d", s / 60, s % 60)
        fun size(bytes: Long): String = when {
            bytes >= 1_000_000 -> String.format(Locale.getDefault(), "%.1f MB", bytes / 1_000_000.0)
            bytes >= 1_000 -> String.format(Locale.getDefault(), "%d kB", bytes / 1_000)
            else -> "$bytes B"
        }

        /** Size and length of a video, read from the file (for the upload). */
        fun videoInfo(path: String): Triple<Int, Int, Int> = runCatching {
            MediaMetadataRetriever().use { r ->
                r.setDataSource(path)
                val w = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toInt() ?: 0
                val h = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toInt() ?: 0
                val rot = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toInt() ?: 0
                val d = ((r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLong() ?: 0) / 1000).toInt()
                if (rot == 90 || rot == 270) Triple(d, h, w) else Triple(d, w, h)
            }
        }.getOrDefault(Triple(0, 0, 0))
    }
}

/**
 * Plays a video or a round video message once, on a white page. Video is motion by nature:
 * it moves only while the user asked for it, then the screen is still again.
 */
class VideoScreen(act: MainActivity, private val title: String, private val path: String, private val roundShape: Boolean,
                  private val save: Boolean = false) : Screen(act) {
    private lateinit var video: VideoView

    override fun build(): View {
        val root = Ink.column(act)
        val bar = Kit.backBar(act, root, title) { act.back() }
        if (save) bar.addView(Kit.tapIcon(act, R.drawable.ic_save, str(R.string.save_gallery)) {
            act.async(this, { Gallery.save(act, path, Gallery.newName("mp4")) }) { r -> act.notice(str(if (r.isSuccess) R.string.saved_media else R.string.save_failed)) }
        }, Kit.iconParams(act))
        val frame = FrameLayout(act)
        root.addView(frame, Ink.fill())
        video = VideoView(act).apply {
            setVideoPath(path)
            setOnClickListener { if (isPlaying) pause() else { seekTo(0); start() } }
            if (roundShape) round()
        }
        val side = if (roundShape) dp(280) else -1
        frame.addView(video, FrameLayout.LayoutParams(side, if (roundShape) side else -2, Gravity.CENTER))
        return root
    }

    override fun onShow() { video.start() }
    override fun onHide() { video.stopPlayback() }
}

/** Keeps a bitmap only while useful: helper for screens that render one image. */
internal fun ImageView.show(b: Bitmap?) { if (b != null) setImageBitmap(b) }

/** All the pinned messages of a chat (from the pinned bar), newest first, with ‹ › pages; tap to read one in full. */
class PinnedScreen(act: MainActivity, private val chat: Chat, private val pinned: List<app.paperchat.data.Message>) : Screen(act) {
    private lateinit var list: LinearLayout
    private lateinit var label: TextView
    private lateinit var prev: TextView
    private lateinit var next: TextView
    private var page = 0

    override fun build(): View {
        val root = Ink.column(act)
        Kit.backBar(act, root, str(R.string.pinned_title)) { act.back() }
        list = Ink.column(act).apply { setPadding(dp(8), dp(4), dp(8), 0) }
        root.addView(list, Ink.fill())
        val footer = Ink.row(act).apply { setPadding(dp(6), dp(2), dp(6), dp(6)) }
        prev = Ink.button(act, "‹", Ink.TITLE) { if (page > 0) { page--; act.turned(); show() } }
            .apply { contentDescription = str(app.paperkit.R.string.paper_prev_desc) }
        next = Ink.button(act, "›", Ink.TITLE) { if ((page + 1) * perPage() < pinned.size) { page++; act.turned(); show() } }
            .apply { contentDescription = str(app.paperkit.R.string.paper_next_desc) }
        label = Kit.text(act, "").apply { gravity = Gravity.CENTER }
        footer.addView(prev, Ink.cell(act, 3)); footer.addView(label, Ink.cell(act, 3)); footer.addView(next, Ink.cell(act, 3))
        root.addView(footer, Ink.full())
        list.addOnLayoutChangeListener { _, _, t, _, b, _, ot, _, ob -> if (b - t != ob - ot) list.post { show() } }
        return root
    }

    private fun perPage() = maxOf(1, (list.height - list.paddingTop) / dp(Kit.ROW_DP))

    private fun show() {
        if (list.height == 0) return
        val n = perPage()
        list.removeAllViews()
        pinned.drop(page * n).take(n).forEach { m ->
            val cell = Ink.column(act)
            val content = Ink.column(act).apply {
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(6), 0, dp(6), 0)
                background = Kit.pressable(act, 0)
                isClickable = true
                contentDescription = m.text
                setOnClickListener { act.push(app.paperkit.TextPagerScreen(act, chat.title, m.text, Kit.BODY)) }
            }
            content.addView(Kit.text(act, "📌 " + m.text.replace('\n', ' '), bold = true).apply { setTextColor(Ink.colors); isDuplicateParentStateEnabled = true }, Ink.full())
            val who = if (m.outgoing) str(R.string.you) else m.sender.ifEmpty { chat.title }
            content.addView(Kit.small(act, who + " · " + Dates.short(act, m.date)).apply { setTextColor(Ink.colors); isDuplicateParentStateEnabled = true }, Ink.full(act, 3))
            cell.addView(content, Ink.fill())
            cell.addView(DashedLine(act), LinearLayout.LayoutParams(-1, dp(2)))
            list.addView(cell, LinearLayout.LayoutParams(-1, dp(Kit.ROW_DP)))
        }
        val pages = maxOf(1, (pinned.size + n - 1) / n)
        label.text = "${page + 1} / $pages"
        prev.isEnabled = page > 0
        next.isEnabled = page + 1 < pages
    }
}
