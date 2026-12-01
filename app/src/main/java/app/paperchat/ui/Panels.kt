package app.paperchat.ui

import android.graphics.Color
import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import app.paperchat.MainActivity
import app.paperchat.R
import app.paperchat.data.StickerInfo
import app.paperchat.data.StickerSetInfo
import app.paperkit.Ink
import app.paperkit.Screen

/**
 * The panel that takes the keyboard's place, as in Telegram: "Emoji" and "Sticker" tabs,
 * pages with ‹ › instead of scrolling. Tapping an emoji writes it; tapping a sticker sends it.
 */
class EmojiPanel(
    private val owner: Screen,
    private val onEmoji: (String) -> Unit,
    private val onBackspace: () -> Unit,
    private val onSticker: (StickerInfo) -> Unit,
) {
    private val act = owner.act as MainActivity
    private val tg get() = act.tg
    private fun dp(v: Number) = Ink.dp(act, v)

    val view: LinearLayout = Ink.column(act)
    private val nav = Ink.row(act)
    private val grid = Ink.column(act)
    private val footer = Ink.row(act)

    var stickersTab = false
        private set
    private var category = 0
    private var page = 0

    private var sets: List<StickerSetInfo>? = null
    /** -1 = recent stickers. */
    var setIndex = -1
        private set
    private var stickers: List<StickerInfo> = emptyList()

    init {
        view.setPadding(dp(6), dp(4), dp(6), dp(4))
        view.addView(Ink.choice(act, listOf(act.getString(R.string.tab_emoji), act.getString(R.string.tab_stickers)), 0, Kit.SMALL) {
            stickersTab = it == 1; page = 0; refresh()
        }, Ink.full())
        view.addView(nav, LinearLayout.LayoutParams(-1, dp(42)))
        view.addView(grid, LinearLayout.LayoutParams(-1, 0, 1f))
        view.addView(footer, LinearLayout.LayoutParams(-1, dp(46)))
        refresh()
    }

    fun showStickers() { if (!stickersTab) { (view.getChildAt(0) as LinearLayout).getChildAt(1).performClick() } }

    private fun refresh() {
        nav.removeAllViews(); grid.removeAllViews(); footer.removeAllViews()
        if (stickersTab) stickerPage() else emojiPage()
    }

    // ---- Emoji ----

    private fun emojiPage() {
        Emoji.CATEGORIES.forEachIndexed { i, (icon, _) ->
            nav.addView(Kit.text(act, icon, 20f).apply {
                gravity = Gravity.CENTER
                isSelected = i == category
                background = if (i == category) Ink.box(act, Color.WHITE, 2, 6) else Kit.pressable(act, 6)
                isClickable = true
                setOnClickListener { category = i; page = 0; refresh() }
            }, Ink.cell(act, 1, -1))
        }
        val list = Emoji.CATEGORIES[category].second
        val perPage = COLS * ROWS
        val pages = (list.size + perPage - 1) / perPage
        page = page.coerceIn(0, maxOf(0, pages - 1))
        val items = list.drop(page * perPage).take(perPage)
        for (r in 0 until ROWS) {
            val row = Ink.row(act)
            for (c in 0 until COLS) {
                val e = items.getOrNull(r * COLS + c)
                row.addView(Kit.text(act, e ?: "", 24f).apply {
                    gravity = Gravity.CENTER
                    if (e != null) { background = Kit.pressable(act, 6); isClickable = true; setOnClickListener { onEmoji(e) } }
                }, Ink.cell(act, 0, -1))
            }
            grid.addView(row, LinearLayout.LayoutParams(-1, 0, 1f))
        }
        pager(page, pages) { page = it; refresh() }
        footer.addView(Kit.tapIcon(act, R.drawable.ic_back, act.getString(R.string.backspace)) { onBackspace() },
            LinearLayout.LayoutParams(dp(56), -1))
    }

    // ---- Stickers ----

    private fun stickerPage() {
        val known = sets
        if (known == null) {
            grid.addView(Kit.small(act, act.getString(app.paperkit.R.string.paper_loading)))
            owner.act.async(owner, { tg.stickerSets() to tg.recentStickers() }) { r ->
                r.onSuccess { (s, recent) -> sets = s; stickers = recent; if (recent.isEmpty() && s.isNotEmpty()) loadSet(0) else refresh() }
                    .onFailure { sets = emptyList(); refresh() }
            }
            return
        }
        val title = if (setIndex < 0) act.getString(R.string.recent) else known[setIndex].title
        nav.addView(Ink.button(act, "‹", Kit.BODY) { loadSet(setIndex - 1) }.apply {
            isEnabled = setIndex > -1; contentDescription = "‹ set"
        }, LinearLayout.LayoutParams(dp(48), -1))
        nav.addView(Kit.text(act, title, Kit.SMALL, bold = true).apply { gravity = Gravity.CENTER }, Ink.cell(act, 2))
        nav.addView(Ink.button(act, "›", Kit.BODY) { loadSet(setIndex + 1) }.apply {
            isEnabled = setIndex + 1 < known.size; contentDescription = "set ›"
        }, LinearLayout.LayoutParams(dp(48), -1))

        if (stickers.isEmpty()) {
            grid.addView(Kit.text(act, act.getString(R.string.no_stickers), lines = 3).apply { setPadding(dp(8), dp(10), dp(8), 0) })
            return
        }
        val perPage = S_COLS * S_ROWS
        val pages = (stickers.size + perPage - 1) / perPage
        page = page.coerceIn(0, maxOf(0, pages - 1))
        val items = stickers.drop(page * perPage).take(perPage)
        val side = dp(64)
        for (r in 0 until S_ROWS) {
            val row = Ink.row(act)
            for (c in 0 until S_COLS) {
                val s = items.getOrNull(r * S_COLS + c)
                val img = ImageView(act).apply {
                    scaleType = ImageView.ScaleType.FIT_CENTER
                    setPadding(dp(4), dp(4), dp(4), dp(4))
                }
                if (s != null) {
                    img.background = Kit.pressable(act, 6)
                    img.isClickable = true
                    img.contentDescription = act.getString(R.string.sticker_desc, s.emoji)
                    img.setOnClickListener { onSticker(s) }
                    MediaCache.cached("st|${s.fileId}|$side")?.let { img.setImageBitmap(it) } ?: owner.act.async(owner,
                        { MediaCache.stickerStill(tg, s, side) }) { res -> res.getOrNull()?.let { img.setImageBitmap(it) } }
                }
                row.addView(img, Ink.cell(act, 0, -1))
            }
            grid.addView(row, LinearLayout.LayoutParams(-1, 0, 1f))
        }
        pager(page, pages) { page = it; refresh() }
    }

    private fun loadSet(i: Int) {
        val known = sets ?: return
        if (i < -1 || i >= known.size) return
        setIndex = i
        page = 0
        owner.act.async(owner, { if (i < 0) tg.recentStickers() else tg.stickers(known[i].id) }) { r ->
            stickers = r.getOrDefault(emptyList()); refresh()
        }
    }

    private fun pager(page: Int, pages: Int, go: (Int) -> Unit) {
        footer.addView(Ink.button(act, "‹", Ink.TITLE) { if (page > 0) go(page - 1) }.apply {
            isEnabled = page > 0; contentDescription = act.getString(app.paperkit.R.string.paper_prev_desc)
        }, Ink.cell(act, 2, -1))
        footer.addView(Kit.text(act, "${page + 1} / ${maxOf(1, pages)}", Kit.SMALL).apply { gravity = Gravity.CENTER }, Ink.cell(act, 2))
        footer.addView(Ink.button(act, "›", Ink.TITLE) { if (page + 1 < pages) go(page + 1) }.apply {
            isEnabled = page + 1 < pages; contentDescription = act.getString(app.paperkit.R.string.paper_next_desc)
        }, Ink.cell(act, 2, -1))
    }

    companion object {
        const val COLS = 7
        const val ROWS = 4
        const val S_COLS = 4
        const val S_ROWS = 2
        const val HEIGHT_DP = 290
    }
}

/** The paperclip's sheet: the same choices as Telegram's attach menu, as big buttons. */
class AttachPanel(owner: Screen, onPick: (Kind) -> Unit) {
    enum class Kind(val label: Int) {
        GALLERY(R.string.attach_gallery), CAMERA(R.string.attach_camera), FILE(R.string.attach_file),
        POLL(R.string.attach_poll), LOCATION(R.string.attach_location), CONTACT(R.string.attach_contact)
    }

    val view: LinearLayout = Ink.column(owner.act).apply {
        val act = owner.act
        setPadding(Ink.dp(act, 6), Ink.dp(act, 6), Ink.dp(act, 6), Ink.dp(act, 6))
        Kind.entries.chunked(2).forEach { kinds ->
            val row = Ink.row(act)
            kinds.forEach { k -> row.addView(Ink.button(act, act.getString(k.label), Kit.BODY) { onPick(k) }, Ink.cell(act, 4)) }
            addView(row, Ink.full())
        }
    }
}

/** Emoji by category (icon, list). Plain Unicode: the Kompakt's font draws them in gray. */
object Emoji {
    private fun split(s: String) = s.split(' ').filter { it.isNotBlank() }

    val CATEGORIES: List<Pair<String, List<String>>> = listOf(
        "😀" to split("😀 😃 😄 😁 😆 😅 😂 🤣 😊 😇 🙂 🙃 😉 😌 😍 🥰 😘 😗 😙 😚 😋 😛 😝 😜 🤪 🤨 🧐 🤓 😎 🥳 😏 😒 😞 😔 😟 😕 🙁 😣 😖 😫 😩 🥺 😢 😭 😤 😠 😡 🤯 😳 🥵 🥶 😱 😨 😰 😥 😓 🤗 🤔 🤭 🤫 🤥 😶 😐 😑 😬 🙄 😯 😦 😧 😮 😲 🥱 😴 🤤 😪 😵 🤐 🥴 🤢 🤮 🤧 😷 🤒 🤕 🤑 🤠 😈 👻 💀 🤖 💩"),
        "👍" to split("👍 👎 👌 🤌 ✌️ 🤞 🤟 🤘 🤙 👈 👉 👆 👇 ☝️ ✋ 🤚 🖐 🖖 👋 👏 🙌 👐 🤲 🙏 ✍️ 💪 🦵 👀 👂 👃 🧠 👶 🧒 👦 👧 🧑 👨 👩 🧓 👴 👵 🤷 🙋 🙆 🙅 🤦 💁 🧑‍💻 🏃 🚶 💃 🕺 👫 👪"),
        "❤️" to split("❤️ 🧡 💛 💚 💙 💜 🖤 🤍 🤎 💔 ❣️ 💕 💞 💓 💗 💖 💘 💝 💯 ✅ ❌ ❓ ❗ ⭐ 🌟 ✨ ⚡ 🔥 💥 🎉 🎊 🎁 🎈 🏆 🥇 🎵 🎶 💤 💬 👋"),
        "🐶" to split("🐶 🐱 🐭 🐹 🐰 🦊 🐻 🐼 🐨 🐯 🦁 🐮 🐷 🐸 🐵 🐔 🐧 🐦 🐤 🦆 🦉 🐴 🦄 🐝 🦋 🐌 🐞 🐢 🐍 🐙 🐬 🐳 🐟 🦀 🌵 🌲 🌳 🌴 🌱 🌿 🍀 🍁 🍂 🌷 🌹 🌻 🌼 🌸 🌞 🌙 ⭐ ☁️ 🌧 ⛄ ❄️ 🌈 🌊"),
        "🍕" to split("🍏 🍎 🍐 🍊 🍋 🍌 🍉 🍇 🍓 🍒 🍑 🥭 🍍 🥥 🥝 🍅 🥑 🥦 🥕 🌽 🥔 🥐 🍞 🧀 🥚 🍳 🥓 🍗 🍖 🍔 🍟 🍕 🥪 🌮 🍝 🍜 🍣 🍦 🍰 🎂 🍫 🍪 🍩 ☕ 🍵 🍺 🍷 🥂 🍸 🧃 🥤"),
        "⚽" to split("⚽ 🏀 🏈 ⚾ 🎾 🏐 🏉 🎱 🏓 🏸 🥅 ⛳ 🚴 🏊 🏄 ⛷ 🏂 🎿 🧘 🎮 🎲 🧩 🎯 🎳 🎸 🎹 🎺 🎻 🥁 🎤 🎧 🎬 🎨 📚 📖 ✏️ 📷 📱 💻 ⌚ 💡 🔑 🏠 🏢 ⛪ 🏥 🏫"),
        "🚗" to split("🚗 🚕 🚙 🚌 🚎 🏎 🚓 🚑 🚒 🚐 🛻 🚚 🚲 🛴 🛵 🏍 🚨 🚆 🚄 🚅 🚇 🚊 🚉 ✈️ 🛫 🛬 🚀 🛸 🚁 ⛵ 🚤 🚢 ⚓ ⛽ 🚦 🗺 🗽 🗼 🏰 🏟 🎡 🏖 🏝 ⛰ 🏔 🗻 🏕 🇮🇹 🇪🇺 🏳️ 🏴"),
    )
}

/** Paging hint used by tests: how many emoji pages a category has. */
internal fun emojiPages(category: Int) = (Emoji.CATEGORIES[category].second.size + EmojiPanel.COLS * EmojiPanel.ROWS - 1) / (EmojiPanel.COLS * EmojiPanel.ROWS)
