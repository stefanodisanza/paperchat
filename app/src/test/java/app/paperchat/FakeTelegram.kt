package app.paperchat

import app.paperchat.data.Auth
import app.paperchat.data.Chat
import app.paperchat.data.ChatKind
import app.paperchat.data.ChatPage
import app.paperchat.data.ReplyQuote
import app.paperchat.data.CodeVia
import app.paperchat.data.Event
import app.paperchat.data.Media
import app.paperchat.data.Message
import app.paperchat.data.Outgoing
import app.paperchat.data.PollOption
import app.paperchat.data.Profile
import app.paperchat.data.StickerFormat
import app.paperchat.data.StickerInfo
import app.paperchat.data.StickerSetInfo
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import java.io.File
import java.util.zip.GZIPOutputStream
import app.paperchat.data.Sending
import app.paperchat.data.Sponsored
import app.paperchat.data.Telegram
import app.paperchat.data.TelegramException

/** Made-up chats (no real people) for tests and screenshots. "Now" is [NOW]. */
class FakeTelegram(start: Auth = Auth.Ready, private val english: Boolean = false) : Telegram {
    /** The same made-up chats in English, for the store screenshots. */
    private fun tr(s: String) = if (english) EN[s] ?: s else s
    private fun Profile.en() = copy(title = tr(title), subtitle = tr(subtitle), bio = tr(bio))
    override var auth: Auth = start
        private set
    override val listeners = app.paperchat.data.Listeners()

    val sent = mutableListOf<Pair<Long, String>>()
    val sentOut = mutableListOf<Pair<Long, Outgoing>>()
    val votes = mutableListOf<Pair<Long, Int>>()
    val read = mutableSetOf<Long>()

    private fun set(a: Auth) { auth = a; listeners.emit(Event.AuthChanged(a)) }

    override fun start() {}
    override fun sendPhone(phone: String) = set(Auth.WaitCode(phone, CodeVia.APP, 5))
    override fun sendCode(code: String) {
        if (code != "12345") throw TelegramException("Codice errato. Riprova.")
        set(Auth.WaitPassword("il nome del gatto"))
    }
    override fun sendPassword(password: String) = set(Auth.Ready)
    override fun sendEmail(email: String) = set(Auth.WaitEmailCode("n***@esempio.it"))
    override fun sendEmailCode(code: String) = set(Auth.Ready)
    override fun logOut() = set(Auth.WaitPhone)

    private val chats = mutableListOf<Chat>()
    private val history = mutableMapOf<Long, MutableList<Message>>() // newest first
    private var nextId = 10_000L

    init {
        fun chat(id: Long, title: String, kind: ChatKind, text: String, minutesAgo: Long, out: Boolean = false,
                 unread: Int = 0, sender: String = "", members: Int = 0, status: String = "", canWrite: Boolean = true) =
            Chat(id, title, kind, text, NOW - minutesAgo * 60, out, sender, unread, members, status, 0, canWrite)

        chats += chat(1, "Giulia Bianchi", ChatKind.PRIVATE, "Allora ci vediamo alle otto davanti al cinema?", 35,
            unread = 2, status = "ultimo accesso alle 11:20")
        chats += chat(2, "Calcetto del giovedì", ChatKind.GROUP, "Porto io il pallone nuovo", 95, sender = "Marco",
            unread = 12, members = 14)
        chats += chat(3, "Notizie E Ink", ChatKind.CHANNEL, "Nuovi schermi a colori: cosa cambia per la lettura", 60 * 5,
            unread = 3, members = 1840, canWrite = false)
        chats += chat(4, "Mamma", ChatKind.PRIVATE, "Ricordati di chiamare la nonna", 60 * 26, out = true, status = "online")
        chats += chat(5, "Messaggi salvati", ChatKind.SAVED, "Codice armadietto palestra: 4417", 60 * 50)
        chats += chat(6, "Luca Ferri", ChatKind.PRIVATE, "Ti mando il PDF stasera", 60 * 74)
        chats += chat(7, "Condominio Via Roma 12", ChatKind.GROUP, "Martedì manca l'acqua dalle 9 alle 12", 60 * 98,
            sender = "Anna", members = 23)
        chats += chat(8, "Bot Meteo", ChatKind.BOT, "Domani: nuvoloso, 9°C", 60 * 24 * 5)
        chats += chat(9, "Sara Conti", ChatKind.PRIVATE, "[Foto] Guarda che tramonto", 60 * 24 * 8)
        chats += chat(10, "Viaggio a Lisbona", ChatKind.GROUP, "Ho prenotato l'ostello", 60 * 24 * 12, out = true, members = 4)
        chats += chat(11, "Paolo Riva", ChatKind.PRIVATE, "Grazie mille!", 60 * 24 * 20)
        chats += chat(12, "Libreria Pagina 7", ChatKind.CHANNEL, "Presentazione del libro sabato alle 18", 60 * 24 * 40,
            members = 512, canWrite = false)
        chats += chat(13, "Elena Marchi", ChatKind.PRIVATE, "Buon compleanno!! 🎉", 60 * 24 * 400)

        val g = mutableListOf<Message>()
        fun msg(chatId: Long, minutesAgo: Long, out: Boolean, text: String, sender: String = "", read: Boolean = true) =
            Message(nextId++, chatId, NOW - minutesAgo * 60, out, sender, text, Sending.SENT, read && out)
        // Private chat, oldest first, then reversed.
        g += msg(1, 60 * 24 * 3 + 300, false, "Hai finito il libro che ti ho prestato?")
        g += msg(1, 60 * 24 * 3 + 290, true, "Quasi, mi mancano due capitoli. È bellissimo")
        g += msg(1, 60 * 24 * 3 + 288, false, "Te l'avevo detto 😄")
        g += msg(1, 60 * 24 + 400, true, "Domani sera sei libera? Danno quel film francese al cinema Odeon")
        g += msg(1, 60 * 24 + 380, false, "Sì! A che ora?")
        g += msg(1, 60 * 24 + 379, true, "Il primo spettacolo è alle 20:30, quello dopo alle 22:40")
        g += msg(1, 60 * 24 + 370, false, "Meglio il primo, il giorno dopo lavoro presto")
        g += msg(1, 60 * 24 + 368, true, "Perfetto, prendo io i biglietti")
        g += msg(1, 125, true, "[Foto] I biglietti").copy(media = Media.Photo(PHOTO, 800, 600, "I biglietti"))
        g += msg(1, 120, true, "Biglietti presi: fila G, posti 7 e 8")
        g += msg(1, 118, false, "Grandissimo, grazie!")
        g += msg(1, 40, true, "Io esco dal lavoro alle sette e mezza, passo a prenderti?", read = true)
        g += msg(1, 37, false, "[Messaggio vocale]").copy(media = Media.Voice(VOICE, 14))
        g += msg(1, 36, false, "No tranquillo, vengo in bici")
        g += msg(1, 35, false, "[Sticker 😺]").copy(media = Media.Sticker(TGS_STICKER))
        g += msg(1, 35, false, "Allora ci vediamo alle otto davanti al cinema?")
        history[1] = g.asReversed().toMutableList()

        val c = mutableListOf<Message>()
        c += msg(2, 60 * 30, false, "Giovedì siamo in 10? Ho prenotato il campo alle 21", "Davide Neri")
        c += msg(2, 60 * 29, false, "Io ci sono", "Marco Gallo")
        c += msg(2, 60 * 28, true, "Presente 👍")
        c += msg(2, 60 * 3, false, "Ricordatevi le pettorine, l'ultima volta erano tutte da me", "Davide Neri").copy(senderId = 201)
        c += msg(2, 110, false, "[Sondaggio: A che ora giovedì?]", "Davide Neri").copy(senderId = 201, media = Media.Poll(
            "A che ora giovedì?", listOf(PollOption("20:00", 30, false), PollOption("21:00", 70, true)), 10, false, false))
        c += msg(2, 100, false, "Qualcuno ha un pallone decente? Il mio è bucato", "Luca Ferri")
        c += msg(2, 95, false, "Porto io il pallone nuovo", "Marco Gallo").copy(senderId = 202)
        history[2] = c.asReversed().toMutableList()

        val n = mutableListOf<Message>()
        n += msg(3, 60 * 30, false, "Gli schermi E Ink consumano energia solo quando cambiano immagine: per questo la batteria dura settimane.")
        n += msg(3, 60 * 5, false, "Nuovi schermi a colori: cosa cambia per la lettura. I pannelli a colori hanno una risoluzione più bassa per ogni colore, ma il testo in bianco e nero resta nitido come prima.")
        history[3] = n.asReversed().toMutableList()
        if (english) {
            chats.replaceAll { it.copy(title = tr(it.title), lastText = tr(it.lastText), status = tr(it.status)) }
            history.values.forEach { list -> list.replaceAll { m ->
                val media = (m.media as? Media.Poll)?.let { p -> p.copy(question = tr(p.question)) } ?: m.media
                m.copy(text = tr(m.text), media = media)
            } }
        }
    }

    override fun chats(offset: Int, limit: Int, archive: Boolean): ChatPage {
        val list = chats.filter { it.archived == archive }
        return ChatPage(list.drop(offset).take(limit), list.size, true)
    }

    override fun archivedCount() = chats.count { it.archived }

    override fun archive(chatId: Long, archived: Boolean) = edit(chatId) { it.copy(archived = archived) }

    override fun mute(chatId: Long, seconds: Int) = edit(chatId) { it.copy(mutedFor = seconds) }

    private fun edit(chatId: Long, change: (Chat) -> Chat) {
        val i = chats.indexOfFirst { it.id == chatId }
        if (i >= 0) chats[i] = change(chats[i])
        listeners.emit(Event.ChatsChanged)
    }

    // ---- My profile ----
    var myProfile = app.paperchat.data.MyProfile(1, "Stefano", "", "+39 333 999 0000", "stefano_e_ink", "Scrivo su carta elettronica",
        app.paperchat.data.Birthday(31, 5, 1992), AVATAR, true, null)
    override fun me() = myProfile.copy(bio = tr(myProfile.bio))
    override fun setName(first: String, last: String) { myProfile = myProfile.copy(firstName = first, lastName = last) }
    override fun setBio(bio: String) { myProfile = myProfile.copy(bio = bio) }
    override fun setUsername(username: String) { myProfile = myProfile.copy(username = username.removePrefix("@")) }
    override fun setBirthday(b: app.paperchat.data.Birthday?) { myProfile = myProfile.copy(birthday = b) }
    var photoSet: String? = null
    override fun setPhoto(path: String) { photoSet = path }
    override fun emojiStatuses() = (0 until 18).map { app.paperchat.data.EmojiChoice(9000L + it, webpSticker(800 + it, "⭐")) }
    var statusSet: Pair<Long?, Int>? = null
    override fun setEmojiStatus(customEmojiId: Long?, seconds: Int) {
        statusSet = customEmojiId to seconds
        myProfile = myProfile.copy(status = emojiStatuses().firstOrNull { it.customEmojiId == customEmojiId })
    }
    // ---- Calls ----
    val callLog = mutableListOf<String>()
    override fun startCall(userId: Long) {
        callLog += "start $userId"
        listeners.emit(Event.CallChanged(app.paperchat.data.CallInfo(77, userId, "Giulia Bianchi", true, app.paperchat.data.CallPhase.RINGING)))
    }
    override fun acceptCall(callId: Int) { callLog += "accept $callId" }
    override fun hangUp(callId: Int, durationSeconds: Int, connectionId: Long) {
        callLog += "hangup $callId"
        listeners.emit(Event.CallChanged(app.paperchat.data.CallInfo(callId, 101, "Giulia Bianchi", true, app.paperchat.data.CallPhase.ENDED, reason = "hungup")))
    }
    override fun sendCallSignaling(callId: Int, data: ByteArray) { callLog += "signal $callId" }
    override fun findChat(query: String): Chat? = if (query.removePrefix("@") == "sara") chat(9) else null

    // ---- Groups and topics ----
    val topicsOf = mutableMapOf<Long, MutableList<app.paperchat.data.Topic>>()
    var created: Triple<String, List<Long>, Boolean>? = null

    override fun contacts() = contactsRaw().map { it.copy(subtitle = tr(it.subtitle)) }
    private fun contactsRaw() = listOf(
        app.paperchat.data.Person(101, "Giulia Bianchi", "+39 333 000 1122"),
        app.paperchat.data.Person(201, "Davide Neri", "ultimo accesso di recente"),
        app.paperchat.data.Person(202, "Marco Gallo", "+39 340 555 0199"),
        app.paperchat.data.Person(203, "Sara Conti", "online"),
    )

    override fun createGroup(title: String, userIds: List<Long>, topics: Boolean): Chat {
        created = Triple(title, userIds, topics)
        val c = Chat(20, title, ChatKind.GROUP, "", NOW, false, "", 0, members = userIds.size + 1, forum = topics, admin = true)
        chats.add(0, c)
        if (topics) topicsOf[20] = mutableListOf(app.paperchat.data.Topic(1, "Generale", general = true))
        return c
    }

    override fun setTopics(chatId: Long, on: Boolean): Chat? {
        edit(chatId) { it.copy(forum = on) }
        if (on) topicsOf.getOrPut(chatId) { mutableListOf(app.paperchat.data.Topic(1, "Generale", general = true)) }
        return chat(chatId)
    }

    override fun topics(chatId: Long) = topicsOf[chatId].orEmpty().toList()
    override fun createTopic(chatId: Long, name: String): app.paperchat.data.Topic {
        val list = topicsOf.getOrPut(chatId) { mutableListOf() }
        return app.paperchat.data.Topic((list.maxOfOrNull { it.id } ?: 1) + 1, name, mine = true).also { list += it }
    }
    private fun editTopic(chatId: Long, topicId: Int, change: (app.paperchat.data.Topic) -> app.paperchat.data.Topic?) {
        val list = topicsOf[chatId] ?: return
        val i = list.indexOfFirst { it.id == topicId }
        if (i < 0) return
        val t = change(list[i])
        if (t == null) list.removeAt(i) else list[i] = t
    }
    override fun renameTopic(chatId: Long, topicId: Int, name: String) = editTopic(chatId, topicId) { it.copy(name = name) }
    override fun closeTopic(chatId: Long, topicId: Int, closed: Boolean) = editTopic(chatId, topicId) { it.copy(closed = closed) }
    override fun deleteTopic(chatId: Long, topicId: Int) = editTopic(chatId, topicId) { null }

    override fun chat(chatId: Long) = chats.firstOrNull { it.id == chatId }

    /** Like TDLib, answer with fewer messages than asked (0 = all of them). */
    var maxPerCall = 0

    override fun history(chatId: Long, fromMessageId: Long, limit: Int, topicId: Int): List<Message> {
        val all = (if (topicId != 0) history[chatId * 1000 + topicId] else history[chatId]) ?: return emptyList()
        val start = if (fromMessageId == 0L) 0 else all.indexOfFirst { it.id == fromMessageId } + 1
        return all.drop(start).take(if (maxPerCall > 0) minOf(limit, maxPerCall) else limit)
    }

    override fun sponsored(chatId: Long) = sponsoredRaw(chatId).map { it.copy(title = tr(it.title), text = tr(it.text), button = tr(it.button)) }
    private fun sponsoredRaw(chatId: Long) =
        if (chatId == 3L) listOf(Sponsored(1, "Carta Fine", "Quaderni di carta riciclata, fatti in Italia.", "Scopri")) else emptyList()

    val sentTopics = mutableListOf<Int>()

    val replies = mutableListOf<Long>()
    /** (from chat, message, to chat) */
    val forwarded = mutableListOf<Triple<Long, Long, Long>>()

    override fun forward(fromChatId: Long, messageId: Long, toChatId: Long) {
        forwarded += Triple(fromChatId, messageId, toChatId)
        val m = history[fromChatId]?.firstOrNull { it.id == messageId } ?: return
        history.getOrPut(toChatId) { mutableListOf() }.add(0, m.copy(id = nextId++, chatId = toChatId, outgoing = true, sender = "", date = NOW))
        listeners.emit(Event.MessagesChanged(toChatId))
    }

    override fun send(chatId: Long, text: String, topicId: Int, replyTo: Long) {
        sent += chatId to text
        replies += replyTo
        sentTopics += topicId
        history.getOrPut(if (topicId != 0) chatId * 1000 + topicId else chatId) { mutableListOf() }.add(0, Message(nextId++, chatId, NOW, true, "", text, Sending.SENT, false,
            reply = if (replyTo != 0L) quoteOf(chatId, replyTo) else null))
        val i = chats.indexOfFirst { it.id == chatId }
        if (i >= 0) chats[i] = chats[i].copy(lastText = text, lastDate = NOW, lastOutgoing = true)
        listeners.emit(Event.MessagesChanged(chatId))
    }

    private fun quoteOf(chatId: Long, id: Long): ReplyQuote? = history[chatId]?.firstOrNull { it.id == id }?.let {
        ReplyQuote(id, if (it.outgoing) "Tu" else it.sender.ifEmpty { chats.firstOrNull { c -> c.id == chatId }?.title ?: "" }, it.text)
    }

    override fun send(chatId: Long, out: Outgoing, topicId: Int, replyTo: Long) {
        sentOut += chatId to out
        replies += replyTo
        val media: Media? = when (out) {
            is Outgoing.Sticker -> Media.Sticker(out.s)
            is Outgoing.Voice -> Media.Voice(VOICE, out.duration)
            is Outgoing.Poll -> Media.Poll(out.question, out.options.map { PollOption(it, 0, false) }, 0, false, out.multiple)
            is Outgoing.Location -> Media.Location(out.latitude, out.longitude)
            else -> null
        }
        history.getOrPut(chatId) { mutableListOf() }.add(0, Message(nextId++, chatId, NOW, true, "", "[media]", Sending.SENT, false, media = media))
        listeners.emit(Event.MessagesChanged(chatId))
    }

    override fun vote(chatId: Long, messageId: Long, option: Int) { votes += messageId to option }

    override fun availableReactions(chatId: Long, messageId: Long) = listOf("👍", "❤️", "😂", "😮", "😢", "🙏", "🔥", "🎉")
    override fun react(chatId: Long, messageId: Long, emoji: String, add: Boolean) {
        val list = history[chatId] ?: return
        val i = list.indexOfFirst { it.id == messageId }
        if (i < 0) return
        val m = list[i]
        val others = m.reactions.filter { it.emoji != emoji }
        val old = m.reactions.firstOrNull { it.emoji == emoji }
        val count = (old?.count ?: 0) + if (add) 1 else -1
        list[i] = m.copy(reactions = if (count > 0) others + app.paperchat.data.Reaction(emoji, count, add) else others)
        listeners.emit(Event.MessagesChanged(chatId))
    }

    override fun pin(chatId: Long, messageId: Long, pin: Boolean) {
        val list = history[chatId] ?: return
        val i = list.indexOfFirst { it.id == messageId }
        if (i >= 0) list[i] = list[i].copy(pinned = pin)
        listeners.emit(Event.MessagesChanged(chatId))
    }

    override fun pinned(chatId: Long, topicId: Int) = history[chatId].orEmpty().filter { it.pinned }

    override fun profile(chatId: Long): Profile? = profileRaw(chatId)?.en()
    private fun profileRaw(chatId: Long): Profile? = when (chatId) {
        1L -> GIULIA
        2L -> Profile("Calcetto del giovedì", "Gruppo · 14 membri", ChatKind.GROUP, bio = "Giovedì alle 21, campo comunale. Portate le pettorine!", chatId = 2)
        else -> chat(chatId)?.let { Profile(it.title, it.status, it.kind, chatId = chatId) }
    }

    override fun userProfile(userId: Long): Profile? = userProfileRaw(userId)?.en()
    private fun userProfileRaw(userId: Long): Profile? = when (userId) {
        101L -> GIULIA
        202L -> Profile("Marco Gallo", "online", ChatKind.PRIVATE, phone = "+39 340 555 0199", username = "@marcogallo", userId = 202, commonGroups = 1)
        else -> Profile("Davide Neri", "ultimo accesso di recente", ChatKind.PRIVATE, username = "@dneri", userId = userId)
    }

    override fun privateChat(userId: Long): Chat? = if (userId == 202L)
        Chat(14, "Marco Gallo", ChatKind.PRIVATE, "", 0, false, "", 0, status = "online") else chat(1)

    /** Like the real server: answers take a while (the screen is laid out before they arrive). */
    var slowMs = 0L

    override fun sharedCount(chatId: Long, kind: app.paperchat.data.SharedKind): Int { Thread.sleep(slowMs); return sharedItems(kind).size }

    override fun shared(chatId: Long, kind: app.paperchat.data.SharedKind, fromMessageId: Long, limit: Int): app.paperchat.data.SharedPage {
        Thread.sleep(slowMs)
        val all = sharedItems(kind)
        val start = if (fromMessageId == 0L) 0 else all.indexOfFirst { it.messageId == fromMessageId } + 1
        val items = all.drop(start).take(limit)
        return app.paperchat.data.SharedPage(items, if (start + items.size < all.size) items.last().messageId else 0)
    }

    private fun sharedItems(kind: app.paperchat.data.SharedKind): List<app.paperchat.data.SharedItem> {
        fun item(i: Int, block: (app.paperchat.data.SharedItem) -> app.paperchat.data.SharedItem) =
            block(app.paperchat.data.SharedItem(5000L + kind.ordinal * 100 + i, NOW - i * 86_400L, kind))
        return when (kind) {
            app.paperchat.data.SharedKind.PHOTOS -> (0 until 14).map { i -> item(i) { it.copy(fileId = PHOTO, thumbFileId = PHOTO, video = i % 5 == 2, duration = 12) } }
            app.paperchat.data.SharedKind.FILES -> listOf("Biglietti_cinema.pdf" to 184_000L, "Ricetta tiramisù.docx" to 22_000L, "Foto vacanze.zip" to 48_200_000L)
                .mapIndexed { i, (n, sz) -> item(i) { it.copy(title = n, size = sz, fileId = 950 + i) } }
            app.paperchat.data.SharedKind.LINKS -> listOf("https://www.cinemaodeon.it/programmazione" to "Programmazione – Cinema Odeon", "https://it.wikipedia.org/wiki/Lisbona" to "Lisbona – Wikipedia")
                .mapIndexed { i, (u, t) -> item(i) { it.copy(url = u, title = t, subtitle = u.removePrefix("https://")) } }
            app.paperchat.data.SharedKind.VOICE -> (0 until 3).map { i -> item(i) { it.copy(title = if (i == 1) "Tu" else "Giulia Bianchi", duration = 14 + i * 7, fileId = VOICE) } }
            app.paperchat.data.SharedKind.MUSIC -> emptyList()
            app.paperchat.data.SharedKind.STARRED -> emptyList()
        }
    }

    override fun stickerSets() = listOf(StickerSetInfo(1, "Gatti di carta"), StickerSetInfo(2, "Saluti"))
    override fun stickers(setId: Long) = (0 until 10).map { i -> webpSticker(500 + setId.toInt() * 20 + i, "😺") }
    override fun recentStickers() = listOf(TGS_STICKER) + (0 until 5).map { webpSticker(600 + it, "👍") }

    /** Fake files: drawn on the fly so screenshots show real images (and a real animated .tgs). */
    override fun download(fileId: Int): String? {
        val dir = File(System.getProperty("java.io.tmpdir"), "paperchat-fake").apply { mkdirs() }
        val f = File(dir, "f$fileId")
        if (f.exists()) return f.absolutePath
        when {
            fileId == TGS_STICKER.fileId -> GZIPOutputStream(f.outputStream()).use { it.write(LOTTIE.toByteArray()) }
            fileId == VOICE -> f.writeBytes(ByteArray(16))
            else -> {
                val side = 320
                val b = Bitmap.createBitmap(side, if (fileId == PHOTO) 240 else side, Bitmap.Config.ARGB_8888)
                val c = Canvas(b)
                val p = Paint(Paint.ANTI_ALIAS_FLAG)
                if (fileId == PHOTO || fileId == AVATAR) {
                    // Gradient "photo": shows the dithering.
                    for (x in 0 until side) { p.color = Color.rgb(x * 255 / side, 120, 255 - x * 255 / side); c.drawLine(x.toFloat(), 0f, x.toFloat(), side.toFloat(), p) }
                    p.color = Color.WHITE; c.drawCircle(side * 0.7f, side * 0.3f, side * 0.12f, p)
                } else {
                    // Sticker: a cat face with transparent background.
                    p.color = Color.rgb(90, 90, 90); c.drawCircle(160f, 170f, 120f, p)
                    val ears = android.graphics.Path().apply { moveTo(50f, 120f); lineTo(70f, 20f); lineTo(130f, 70f); moveTo(270f, 120f); lineTo(250f, 20f); lineTo(190f, 70f) }
                    c.drawPath(ears, p)
                    p.color = Color.WHITE; c.drawCircle(115f, 150f, 22f, p); c.drawCircle(205f, 150f, 22f, p)
                    p.color = Color.BLACK; c.drawCircle(115f, 152f, 10f + (fileId % 3) * 3, p); c.drawCircle(205f, 152f, 10f, p)
                }
                f.outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
            }
        }
        return f.absolutePath
    }

    /** Simulates a message arriving from someone else (for notification tests). */
    fun receive(chatId: Long, text: String, sender: String = "") {
        val c = chat(chatId) ?: return
        val m = Message(nextId++, chatId, NOW, false, sender, text)
        history.getOrPut(chatId) { mutableListOf() }.add(0, m)
        listeners.emit(Event.MessagesChanged(chatId))
        listeners.emit(Event.NewMessage(chatId, m.id, c.title, sender, text, NOW, c.kind == ChatKind.GROUP, c.unread + 1))
    }

    override fun open(chatId: Long) {}
    override fun close(chatId: Long) {}
    override fun markRead(chatId: Long, messageIds: List<Long>) { read += messageIds }

    companion object {
        val EN = mapOf(
            "A che ora giovedì?" to "What time on Thursday?",
            "Allora ci vediamo alle otto davanti al cinema?" to "So we meet at eight outside the cinema?",
            "Biglietti presi: fila G, posti 7 e 8" to "Tickets booked: row G, seats 7 and 8",
            "Bot Meteo" to "Weather Bot",
            "Buon compleanno!! 🎉" to "Happy birthday!! 🎉",
            "Calcetto del giovedì" to "Thursday football",
            "Carta Fine" to "Fine Paper",
            "Codice armadietto palestra: 4417" to "Gym locker code: 4417",
            "Condominio Via Roma 12" to "Elm Street 12 residents",
            "Domani sera sei libera? Danno quel film francese al cinema Odeon" to "Are you free tomorrow night? The Odeon is showing that French film",
            "Domani: nuvoloso, 9°C" to "Tomorrow: cloudy, 9°C",
            "Foto vacanze.zip" to "Holiday photos.zip",
            "Gatti di carta" to "Paper cats",
            "Giovedì alle 21, campo comunale. Portate le pettorine!" to "Thursday at 9 pm, town pitch. Bring the bibs!",
            "Giovedì siamo in 10? Ho prenotato il campo alle 21" to "Are we 10 on Thursday? I booked the pitch for 9 pm",
            "Gli schermi E Ink consumano energia solo quando cambiano immagine: per questo la batteria dura settimane." to "E Ink screens only use power when the picture changes: that is why the battery lasts weeks.",
            "Grandissimo, grazie!" to "You're the best, thanks!",
            "Grazie mille!" to "Thanks a lot!",
            "Gruppo · 14 membri" to "Group · 14 members",
            "Hai finito il libro che ti ho prestato?" to "Did you finish the book I lent you?",
            "Ho prenotato l'ostello" to "I booked the hostel",
            "I biglietti" to "The tickets",
            "Il primo spettacolo è alle 20:30, quello dopo alle 22:40" to "The first show is at 8:30 pm, the next one at 10:40 pm",
            "Io ci sono" to "I'm in",
            "Io esco dal lavoro alle sette e mezza, passo a prenderti?" to "I leave work at half past seven, shall I pick you up?",
            "Lettrice compulsiva 📚 e ciclista urbana" to "Compulsive reader 📚 and city cyclist",
            "Libreria Pagina 7" to "Page 7 Bookshop",
            "Lisbona – Wikipedia" to "Lisbon – Wikipedia",
            "Martedì manca l'acqua dalle 9 alle 12" to "No water on Tuesday from 9 to 12",
            "Meglio il primo, il giorno dopo lavoro presto" to "The first one, I work early the day after",
            "Messaggi salvati" to "Saved Messages",
            "No tranquillo, vengo in bici" to "No worries, I'll come by bike",
            "Notizie E Ink" to "E Ink News",
            "Nuovi schermi a colori: cosa cambia per la lettura" to "New colour screens: what changes for reading",
            "Nuovi schermi a colori: cosa cambia per la lettura. I pannelli a colori hanno una risoluzione più bassa per ogni colore, ma il testo in bianco e nero resta nitido come prima." to "New colour screens: what changes for reading. Colour panels have a lower resolution for each colour, but black and white text stays as sharp as before.",
            "Perfetto, prendo io i biglietti" to "Great, I'll get the tickets",
            "Porto io il pallone nuovo" to "I'll bring the new ball",
            "Presentazione del libro sabato alle 18" to "Book launch on Saturday at 6 pm",
            "Presente 👍" to "Count me in 👍",
            "Programmazione – Cinema Odeon" to "What's on – Odeon Cinema",
            "Quaderni di carta riciclata, fatti in Italia." to "Recycled paper notebooks, made in Italy.",
            "Qualcuno ha un pallone decente? Il mio è bucato" to "Does anyone have a decent ball? Mine is flat",
            "Quasi, mi mancano due capitoli. È bellissimo" to "Almost, two chapters to go. It's beautiful",
            "Ricetta tiramisù.docx" to "Tiramisu recipe.docx",
            "Ricordatevi le pettorine, l'ultima volta erano tutte da me" to "Remember the bibs, last time I had them all",
            "Ricordati di chiamare la nonna" to "Remember to call grandma",
            "Scrivo su carta elettronica" to "Writing on electronic paper",
            "Sì! A che ora?" to "Yes! What time?",
            "Te l'avevo detto 😄" to "Told you 😄",
            "Ti mando il PDF stasera" to "I'll send you the PDF tonight",
            "Viaggio a Lisbona" to "Lisbon trip",
            "[Foto] Guarda che tramonto" to "[Photo] Look at this sunset",
            "[Foto] I biglietti" to "[Photo] The tickets",
            "[Messaggio vocale]" to "[Voice message]",
            "[Sondaggio: A che ora giovedì?]" to "[Poll: What time on Thursday?]",
            "Mamma" to "Mum",
            "ultimo accesso alle 11:20" to "last seen at 11:20",
            "ultimo accesso di recente" to "last seen recently",
            "Scopri" to "Discover"
        )

        const val PHOTO = 900
        const val AVATAR = 901
        const val VOICE = 902
        val TGS_STICKER = StickerInfo(700, "tgs-remote", StickerFormat.TGS, 512, 512, "😺")
        fun webpSticker(id: Int, emoji: String) = StickerInfo(id, "remote-$id", StickerFormat.WEBP, 512, 512, emoji)
        val GIULIA = Profile("Giulia Bianchi", "ultimo accesso alle 11:20", ChatKind.PRIVATE, phone = "+39 333 000 1122",
            username = "@giulia.b", bio = "Lettrice compulsiva 📚 e ciclista urbana", birthday = "14/3", link = "t.me/giulia.b",
            photoFileId = AVATAR, userId = 101, chatId = 1, commonGroups = 2)

        /** Minimal Lottie animation (what a .tgs contains, before gzip): a dark circle moving down. */
        val LOTTIE = """{"v":"5.7.4","fr":30,"ip":0,"op":30,"w":512,"h":512,"nm":"t","ddd":0,"assets":[],"layers":[{"ddd":0,"ind":1,"ty":4,"nm":"c","sr":1,"ks":{"o":{"a":0,"k":100},"r":{"a":0,"k":0},"p":{"a":1,"k":[{"t":0,"s":[256,180,0],"i":{"x":0.5,"y":0.5},"o":{"x":0.5,"y":0.5}},{"t":30,"s":[256,330,0]}]},"a":{"a":0,"k":[0,0,0]},"s":{"a":0,"k":[100,100,100]}},"ao":0,"shapes":[{"ty":"gr","nm":"g","it":[{"ty":"el","nm":"e","p":{"a":0,"k":[0,0]},"s":{"a":0,"k":[300,300]}},{"ty":"fl","nm":"f","c":{"a":0,"k":[0.25,0.25,0.25,1]},"o":{"a":0,"k":100}},{"ty":"tr","p":{"a":0,"k":[0,0]},"a":{"a":0,"k":[0,0]},"s":{"a":0,"k":[100,100]},"r":{"a":0,"k":0},"o":{"a":0,"k":100}}]}],"ip":0,"op":30,"st":0,"bm":0}]}"""

        /** 1 dicembre 2026, 11:53 (Europe/Rome), like the Kompakt screenshots. */
        const val NOW = 1_796_122_380L
    }
}
