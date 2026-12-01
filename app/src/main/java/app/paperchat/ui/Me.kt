package app.paperchat.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import app.paperchat.MainActivity
import app.paperchat.R
import app.paperchat.data.Birthday
import app.paperchat.data.EmojiChoice
import app.paperchat.data.MyProfile
import app.paperchat.data.Person
import app.paperkit.Ink
import app.paperkit.Screen
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val Screen.main get() = act as MainActivity
private val Screen.tg get() = main.tg

// ---- Bottom bar: Chat, Contacts, Profile ----

enum class Tab { CHATS, CONTACTS, PROFILE }

/**
 * The bar at the bottom of the main screens, as in Telegram: icon and name; the current one is inverted.
 * Switching replaces the screen (no stack of tabs), one E Ink refresh.
 */
fun Screen.tabs(root: LinearLayout, current: Tab) {
    root.addView(Kit.thickLine(act), LinearLayout.LayoutParams(-1, Ink.dp(act, 1.5f)))
    val bar = Ink.row(act).apply { setPadding(Ink.dp(act, 4), Ink.dp(act, 2), Ink.dp(act, 4), Ink.dp(act, 2)) }
    listOf(Triple(Tab.CHATS, R.drawable.ic_tab_chats, R.string.tab_chats),
        Triple(Tab.CONTACTS, R.drawable.ic_tab_contacts, R.string.tab_contacts),
        Triple(Tab.PROFILE, R.drawable.ic_tab_profile, R.string.tab_profile)).forEach { (tab, icon, label) ->
        val cell = Ink.column(act).apply {
            gravity = Gravity.CENTER
            isClickable = true
            isSelected = tab == current
            contentDescription = act.getString(label)
            background = android.graphics.drawable.StateListDrawable().apply {
                val black = Ink.box(act, android.graphics.Color.BLACK, 0, 8)
                addState(intArrayOf(android.R.attr.state_pressed), black)
                addState(intArrayOf(android.R.attr.state_selected), black)
                addState(intArrayOf(), android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT))
            }
            setOnClickListener { if (tab != current) act.replace(screenFor(main, tab)) }
        }
        cell.addView(ImageView(act).apply { setImageResource(icon); imageTintList = Ink.colors; isDuplicateParentStateEnabled = true },
            LinearLayout.LayoutParams(Ink.dp(act, 26), Ink.dp(act, 26)))
        cell.addView(Kit.text(act, act.getString(label), Kit.SMALL - 1).apply {
            setTextColor(Ink.colors); isDuplicateParentStateEnabled = true; gravity = Gravity.CENTER
        }, LinearLayout.LayoutParams(-2, -2))
        bar.addView(cell, LinearLayout.LayoutParams(0, Ink.dp(act, 50), 1f).apply { setMargins(Ink.dp(act, 3), 0, Ink.dp(act, 3), 0) })
    }
    root.addView(bar, Ink.full())
}

fun screenFor(act: MainActivity, tab: Tab): Screen = when (tab) {
    Tab.CHATS -> ChatListScreen(act)
    Tab.CONTACTS -> ContactsScreen(act, newChat = false)
    Tab.PROFILE -> MyProfileScreen(act)
}

// ---- Contacts and new chat ----

/**
 * Telegram contacts, with a search by @username or phone number. As a tab ([newChat] false) or as the
 * "+" → new chat page, which also offers "Nuovo gruppo" at the top.
 */
class ContactsScreen(act: MainActivity, private val newChat: Boolean) : Screen(act) {
    private var contacts: List<Person> = emptyList()
    private lateinit var list: LinearLayout
    private lateinit var label: TextView
    private lateinit var prev: TextView
    private lateinit var next: TextView
    private lateinit var query: EditText
    var page = 0
        private set

    override fun build(): View {
        val root = Ink.column(act)
        if (newChat) Kit.backBar(act, root, str(R.string.new_chat)) { act.back() }
        else {
            val bar = Kit.bar(act, root, str(R.string.tab_contacts))
            bar.addView(Kit.primaryIcon(act, R.drawable.ic_plus, str(R.string.new_chat)) { act.push(ContactsScreen(main, newChat = true)) },
                LinearLayout.LayoutParams(dp(44), dp(44)).apply { marginEnd = dp(6) })
        }
        val top = Ink.column(act).apply { setPadding(dp(10), dp(8), dp(10), 0) }
        if (newChat) top.addView(Ink.button(act, "👥  " + str(R.string.new_group), Kit.BODY) { act.push(NewGroupScreen(main)) }, Ink.full())
        val searchRow = Ink.row(act)
        query = Ink.field(act, str(R.string.search_hint), android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH) { search() }
            .apply { textSize = Kit.BODY }
        searchRow.addView(query, LinearLayout.LayoutParams(0, -2, 1f))
        searchRow.addView(Ink.button(act, str(R.string.search), Kit.SMALL) { search() }, LinearLayout.LayoutParams(-2, -2).apply { marginStart = dp(6) })
        top.addView(searchRow, Ink.full(act, if (newChat) 8 else 0))
        root.addView(top, Ink.full())

        list = Ink.column(act).apply { setPadding(dp(6), dp(4), dp(6), 0) }
        root.addView(list, Ink.fill())
        val footer = Ink.row(act).apply { setPadding(dp(6), dp(2), dp(6), dp(4)) }
        prev = Ink.button(act, "‹", Ink.TITLE) { if (page > 0) { page--; act.turned(); show() } }
            .apply { contentDescription = str(app.paperkit.R.string.paper_prev_desc) }
        next = Ink.button(act, "›", Ink.TITLE) { if ((page + 1) * perPage() < contacts.size) { page++; act.turned(); show() } }
            .apply { contentDescription = str(app.paperkit.R.string.paper_next_desc) }
        label = Kit.text(act, "").apply { gravity = Gravity.CENTER }
        footer.addView(prev, Ink.cell(act, 3)); footer.addView(label, Ink.cell(act, 3)); footer.addView(next, Ink.cell(act, 3))
        root.addView(footer, Ink.full())
        if (!newChat) tabs(root, Tab.CONTACTS)
        list.addOnLayoutChangeListener { _, _, t, _, b, _, ot, _, ob -> if (b - t != ob - ot) list.post { show() } }
        act.async(this, { tg.contacts() }) { r -> contacts = r.getOrDefault(emptyList()); show() }
        return root
    }

    private fun perPage() = maxOf(1, (list.height - list.paddingTop) / dp(Kit.ROW_DP))

    private fun show() {
        if (list.height == 0) return
        val n = perPage()
        list.removeAllViews()
        if (contacts.isEmpty()) list.addView(Kit.text(act, str(R.string.contacts_empty)).apply { setPadding(dp(8), dp(16), 0, 0) })
        contacts.drop(page * n).take(n).forEach { c ->
            list.addView(listRow(c.name, c.subtitle, onLong = {
                act.push(ProfileScreen(main, { tg.userProfile(c.userId) }))
            }) {
                act.async(this, { tg.privateChat(c.userId) }) { r -> r.getOrNull()?.let { open(it) } }
            }, LinearLayout.LayoutParams(-1, dp(Kit.ROW_DP)))
        }
        val pages = maxOf(1, (contacts.size + n - 1) / n)
        label.text = "${page + 1} / $pages"
        prev.isEnabled = page > 0
        next.isEnabled = page + 1 < pages
    }

    private fun open(chat: app.paperchat.data.Chat) {
        if (newChat) act.back()
        openChat(main, chat)
    }

    private fun search() {
        val q = query.text.toString().trim()
        if (q.isEmpty()) return
        act.hideKeyboard()
        act.async(this, { tg.findChat(q) }) { r ->
            r.getOrNull()?.let { open(it) } ?: act.notice(str(R.string.not_found))
        }
    }
}

// ---- My profile ----

/**
 * The personal profile, as in Telegram: photo (tap to change), name and emoji status, phone, username, bio, birthday.
 * Tap a row to change it.
 */
class MyProfileScreen(act: MainActivity) : Screen(act) {
    var me: MyProfile? = null
        private set
    private lateinit var body: LinearLayout

    override fun build(): View {
        val root = Ink.column(act)
        val bar = Kit.bar(act, root, str(R.string.tab_profile))
        bar.addView(Kit.tapIcon(act, R.drawable.ic_more, str(R.string.settings)) { act.push(SettingsScreen(main)) }, Kit.iconParams(act))
        body = Ink.column(act)
        root.addView(body, Ink.fill())
        tabs(root, Tab.PROFILE)
        return root
    }

    override fun onShow() {
        act.async(this, { tg.me() }) { r -> r.getOrNull()?.let { show(it) } }
    }

    private fun show(p: MyProfile) {
        me = p
        body.removeAllViews()
        val head = Ink.row(act).apply { setPadding(dp(14), dp(12), dp(14), dp(8)) }
        val photo = ImageView(act).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            background = Ink.box(act, android.graphics.Color.WHITE, 1.5f, 40)
            round()
            isClickable = true
            contentDescription = str(R.string.change_photo)
            setOnClickListener { pickPhoto() }
        }
        head.addView(photo, LinearLayout.LayoutParams(dp(76), dp(76)))
        val names = Ink.column(act)
        val nameRow = Ink.row(act)
        nameRow.addView(Kit.text(act, listOf(p.firstName, p.lastName).filter { it.isNotBlank() }.joinToString(" "), Kit.NAME, bold = true),
            LinearLayout.LayoutParams(0, -2, 1f).apply { weight = 0f; width = -2 })
        val status = ImageView(act).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            isClickable = true
            contentDescription = str(R.string.emoji_status)
            background = Kit.pressable(act, 6)
            setOnClickListener { act.push(EmojiStatusScreen(main, p.premium)) }
            if (p.status == null) setImageResource(R.drawable.ic_star_outline)
        }
        nameRow.addView(status, LinearLayout.LayoutParams(dp(34), dp(34)).apply { marginStart = dp(6) })
        names.addView(nameRow, Ink.full())
        names.addView(Ink.button(act, str(R.string.change_photo), Kit.SMALL) { pickPhoto() }.apply { minHeight = dp(36) },
            LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(4) })
        head.addView(names, LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = dp(14) })
        body.addView(head, Ink.full())
        body.addView(Kit.thickLine(act), LinearLayout.LayoutParams(-1, dp(1.5f)))
        if (p.photoFileId != 0) act.async(this, { MediaCache.image(tg, p.photoFileId, dp(76)) }) { r -> r.getOrNull()?.let { photo.setImageBitmap(it) } }
        p.status?.let { s ->
            act.async(this, { MediaCache.stickerStill(tg, s.sticker, dp(34)) }) { r -> r.getOrNull()?.let { status.setImageBitmap(it) } }
        }

        row(str(R.string.emoji_status), when {
            p.status == null -> str(R.string.emoji_status_none)
            p.statusUntil > 0 -> s(p.status.sticker.emoji) + "  " + str(R.string.emoji_status_until,
                SimpleDateFormat("d MMM, HH:mm", Locale.getDefault()).format(Date(p.statusUntil * 1000)).replace(".", ""))
            else -> s(p.status.sticker.emoji)
        }) { act.push(EmojiStatusScreen(main, p.premium)) }
        row(str(R.string.name), listOf(p.firstName, p.lastName).filter { it.isNotBlank() }.joinToString(" ")) {
            act.push(EditFieldsScreen(main, str(R.string.name), listOf(
                Field(str(R.string.first_name), p.firstName), Field(str(R.string.last_name), p.lastName))) { v ->
                if (v[0].isBlank()) null else { tg.setName(v[0].trim(), v[1].trim()); "" }
            })
        }
        row(str(R.string.phone), p.phone) {
            act.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("phone", p.phone))
            act.notice(str(R.string.phone_copied) + ". " + str(R.string.phone_change_info))
        }
        row(str(R.string.username), if (p.username.isNotEmpty()) "@" + p.username else str(R.string.not_set)) {
            act.push(EditFieldsScreen(main, str(R.string.username), listOf(Field(str(R.string.username_hint), p.username)),
                info = str(R.string.username_info)) { v -> tg.setUsername(v[0].trim()); "" })
        }
        row(str(R.string.bio), p.bio.ifEmpty { str(R.string.not_set) }) {
            act.push(EditFieldsScreen(main, str(R.string.bio), listOf(Field(str(R.string.bio_hint), p.bio, maxLength = 70, multiLine = true)))
            { v -> tg.setBio(v[0].trim()); "" })
        }
        row(str(R.string.birthday), p.birthday?.toString() ?: str(R.string.not_set)) {
            val b = p.birthday
            act.push(EditFieldsScreen(main, str(R.string.birthday), listOf(
                Field(str(R.string.birthday_day), b?.day?.toString() ?: "", number = true),
                Field(str(R.string.birthday_month), b?.month?.toString() ?: "", number = true),
                Field(str(R.string.birthday_year), b?.year?.takeIf { it > 0 }?.toString() ?: "", number = true)),
                removable = b != null) { v ->
                if (v.all { it.isBlank() }) { tg.setBirthday(null); return@EditFieldsScreen "" }
                val d = v[0].toIntOrNull(); val m = v[1].toIntOrNull(); val y = v[2].toIntOrNull() ?: 0
                if (d == null || m == null || d !in 1..31 || m !in 1..12 || (y != 0 && y !in 1900..2100)) null
                else { tg.setBirthday(Birthday(d, m, y)); "" }
            })
        }
    }

    private fun s(emoji: String) = emoji.ifEmpty { "⭐" }

    private fun row(label: String, value: String, onClick: () -> Unit) {
        val r = Ink.column(act).apply {
            setPadding(dp(14), dp(5), dp(14), dp(5))
            background = Kit.pressable(act, 0)
            isClickable = true
            contentDescription = label
            setOnClickListener { onClick() }
        }
        r.addView(Kit.small(act, label).apply { setTextColor(Ink.colors); isDuplicateParentStateEnabled = true }, Ink.full())
        r.addView(Kit.text(act, value, lines = 2).apply { setTextColor(Ink.colors); isDuplicateParentStateEnabled = true }, Ink.full(act, 1))
        body.addView(r, Ink.full())
        body.addView(DashedLine(act), LinearLayout.LayoutParams(-1, dp(2)).apply { setMargins(dp(14), 0, dp(14), 0) })
    }

    /** Gallery → square crop (as Telegram's avatars) → upload. */
    private fun pickPhoto() {
        main.launch(Intent(Intent.ACTION_GET_CONTENT).setType("image/*").addCategory(Intent.CATEGORY_OPENABLE)) { data ->
            val uri = data?.data ?: return@launch
            act.notice(str(R.string.opening))
            act.async(this, {
                val src = main.copyToCache(uri)
                val square = squareJpeg(src, File(act.cacheDir, "avatar-${System.currentTimeMillis()}.jpg"))
                tg.setPhoto(square.absolutePath)
            }) { r ->
                r.onSuccess { act.notice(str(R.string.photo_updated)); onShow() }
                    .onFailure { act.notice(it.message ?: str(app.paperkit.R.string.paper_error)) }
            }
        }
    }

    companion object {
        /** Centre square, at most 800 px, as JPEG. */
        fun squareJpeg(src: File, out: File): File {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(src.absolutePath, bounds)
            var sample = 1
            while (minOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= 800) sample *= 2
            val raw = BitmapFactory.decodeFile(src.absolutePath, BitmapFactory.Options().apply { inSampleSize = sample })
                ?: throw IllegalArgumentException("not an image")
            val side = minOf(raw.width, raw.height)
            var sq = Bitmap.createBitmap(raw, (raw.width - side) / 2, (raw.height - side) / 2, side, side)
            if (side > 800) sq = Bitmap.createScaledBitmap(sq, 800, 800, true)
            out.outputStream().use { sq.compress(Bitmap.CompressFormat.JPEG, 90, it) }
            return out
        }
    }
}

data class Field(val hint: String, val value: String, val number: Boolean = false, val maxLength: Int = 0, val multiLine: Boolean = false)

/**
 * Editing one or more values (name, username, bio, birthday). [save] runs off the main thread and returns
 * null when the input is not valid; Telegram's refusals are shown as they come.
 */
class EditFieldsScreen(
    act: MainActivity,
    private val title: String,
    private val fields: List<Field>,
    private val info: String = "",
    private val removable: Boolean = false,
    private val save: (List<String>) -> String?,
) : Screen(act) {
    private val inputs = mutableListOf<EditText>()

    override fun build(): View {
        val root = Ink.column(act)
        Kit.backBar(act, root, title) { act.back() }
        val body = Ink.column(act).apply { setPadding(dp(14), dp(12), dp(14), dp(10)) }
        root.addView(body, Ink.fill())
        fields.forEach { f ->
            val e = Ink.field(act, f.hint).apply {
                textSize = Kit.BODY
                setText(f.value)
                if (f.number) inputType = InputType.TYPE_CLASS_NUMBER
                if (f.maxLength > 0) filters = arrayOf(android.text.InputFilter.LengthFilter(f.maxLength))
                if (f.multiLine) { isSingleLine = false; maxLines = 4; minLines = 2; gravity = Gravity.TOP; setPadding(dp(10), dp(8), dp(10), dp(8)) }
            }
            inputs += e
            body.addView(Kit.small(act, f.hint), Ink.full(act, if (inputs.size == 1) 0 else 10))
            body.addView(e, Ink.full(act, 3))
        }
        if (info.isNotEmpty()) body.addView(Kit.small(act, info).apply { maxLines = 4 }, Ink.full(act, 8))
        body.addView(Ink.button(act, str(R.string.save), Kit.BODY) { run(inputs.map { it.text.toString() }) }, Ink.full(act, 16))
        if (removable) body.addView(Ink.button(act, str(R.string.remove), Kit.BODY) { run(fields.map { "" }) }, Ink.full(act, 8))
        return root
    }

    private fun run(values: List<String>) {
        act.hideKeyboard()
        act.async(this, { save(values) }) { r ->
            r.onSuccess { ok -> if (ok == null) act.notice(str(R.string.birthday_invalid)) else { act.notice(str(R.string.saved)); act.back() } }
                .onFailure { act.notice(it.message ?: str(app.paperkit.R.string.paper_error)) }
        }
    }
}

/**
 * Emoji status (Telegram Premium): the star next to the name becomes another emoji, as in Telegram.
 * A grid of statuses with ‹ › pages, then how long: always, 1 hour, 8 hours, 2 days.
 */
class EmojiStatusScreen(act: MainActivity, private val premium: Boolean) : Screen(act) {
    private var choices: List<EmojiChoice> = emptyList()
    private lateinit var grid: LinearLayout
    private lateinit var label: TextView
    private lateinit var prev: TextView
    private lateinit var next: TextView
    var page = 0
        private set
    var chosen: EmojiChoice? = null
        private set
    private var duration = 0

    override fun build(): View {
        val root = Ink.column(act)
        Kit.backBar(act, root, str(R.string.emoji_status)) { act.back() }
        val body = Ink.column(act).apply { setPadding(dp(10), dp(8), dp(10), 0) }
        root.addView(body, Ink.fill())
        if (!premium) {
            body.addView(Kit.text(act, str(R.string.status_premium_only), lines = 4), Ink.full())
            return root
        }
        body.addView(Kit.small(act, str(R.string.status_for)), Ink.full())
        val durations = listOf(R.string.status_forever to 0, R.string.status_1h to 3600, R.string.status_8h to 8 * 3600, R.string.status_2d to 2 * 86400)
        body.addView(Ink.choice(act, durations.map { str(it.first) }, 0, Kit.SMALL) { duration = durations[it].second }, Ink.full(act, 4))
        grid = Ink.column(act)
        body.addView(grid, Ink.fill())
        body.addView(Ink.button(act, str(R.string.status_remove), Kit.SMALL) { set(null) }, Ink.full(act, 4))
        val footer = Ink.row(act).apply { setPadding(0, dp(4), 0, dp(6)) }
        prev = Ink.button(act, "‹", Ink.TITLE) { if (page > 0) { page--; act.turned(); show() } }
            .apply { contentDescription = str(app.paperkit.R.string.paper_prev_desc) }
        next = Ink.button(act, "›", Ink.TITLE) { if ((page + 1) * PER_PAGE < choices.size) { page++; act.turned(); show() } }
            .apply { contentDescription = str(app.paperkit.R.string.paper_next_desc) }
        label = Kit.text(act, "").apply { gravity = Gravity.CENTER }
        footer.addView(prev, Ink.cell(act, 3)); footer.addView(label, Ink.cell(act, 3)); footer.addView(next, Ink.cell(act, 3))
        body.addView(footer, Ink.full())
        grid.addView(Kit.small(act, str(app.paperkit.R.string.paper_loading)))
        act.async(this, { tg.emojiStatuses() }) { r -> choices = r.getOrDefault(emptyList()); show() }
        return root
    }

    private fun show() {
        grid.removeAllViews()
        val side = dp(62)
        choices.drop(page * PER_PAGE).take(PER_PAGE).chunked(COLS).forEach { rowItems ->
            val row = Ink.row(act)
            rowItems.forEach { c ->
                val img = ImageView(act).apply {
                    scaleType = ImageView.ScaleType.FIT_CENTER
                    setPadding(dp(6), dp(6), dp(6), dp(6))
                    background = Kit.pressable(act, 6)
                    isClickable = true
                    contentDescription = str(R.string.emoji_status) + " " + c.sticker.emoji
                    setOnClickListener { set(c) }
                }
                MediaCache.cached("st|${c.sticker.fileId}|$side")?.let { img.setImageBitmap(it) }
                    ?: act.async(this, { MediaCache.stickerStill(tg, c.sticker, side) }) { r -> r.getOrNull()?.let { img.setImageBitmap(it) } }
                row.addView(img, LinearLayout.LayoutParams(0, side, 1f))
            }
            repeat(COLS - rowItems.size) { row.addView(View(act), LinearLayout.LayoutParams(0, side, 1f)) }
            grid.addView(row, Ink.full())
        }
        val pages = maxOf(1, (choices.size + PER_PAGE - 1) / PER_PAGE)
        label.text = "${page + 1} / $pages"
        prev.isEnabled = page > 0
        next.isEnabled = page + 1 < pages
    }

    private fun set(c: EmojiChoice?) {
        chosen = c
        act.async(this, { tg.setEmojiStatus(c?.customEmojiId, duration) }) { r ->
            r.onSuccess { act.notice(str(R.string.status_set)); act.back() }
                .onFailure { act.notice(it.message ?: str(app.paperkit.R.string.paper_error)) }
        }
    }

    companion object {
        const val COLS = 4
        const val PER_PAGE = 16
    }
}
