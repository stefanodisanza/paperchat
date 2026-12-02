package app.paperchat.data

import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import app.paperchat.BuildConfig
import app.paperchat.R
import app.paperchat.ui.Dates
import org.drinkless.tdlib.Client
import org.drinkless.tdlib.TdApi
import java.io.File
import java.io.IOException
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** A request refused by Telegram, with a message the user can read. */
class TelegramException(message: String) : IOException(message)

/**
 * [Telegram] on top of TDLib (official library, Java interface, built by tools/build-tdlib.sh).
 *
 * TDLib keeps its own database in the app's private storage and sends every change as an update:
 * chats, users and groups are cached here from those updates; history is asked on demand.
 */
class TdTelegram(private val ctx: Context) : Telegram {

    @Volatile override var auth: Auth = Auth.Starting
        private set
    override val listeners = Listeners()

    @Volatile private var client: Client? = null
    private val lock = Any()
    private val chats = ConcurrentHashMap<Long, TdApi.Chat>()
    private val users = ConcurrentHashMap<Long, TdApi.User>()
    private val basicGroups = ConcurrentHashMap<Long, TdApi.BasicGroup>()
    private val supergroups = ConcurrentHashMap<Long, TdApi.Supergroup>()
    @Volatile private var allChatsLoaded = false
    @Volatile private var allArchiveLoaded = false
    @Volatile private var myId = 0L

    private val main = Handler(Looper.getMainLooper())
    private var chatsPending = false

    override fun start() {
        if (client != null) return
        runCatching { Client.execute(TdApi.SetLogVerbosityLevel(1)) }
        client = Client.create({ onUpdate(it) }, null, null)
    }

    private fun emit(e: Event) = listeners.emit(e)

    /** Default mute settings for private chats, groups and channels (0 = not muted). */
    private val scopeMute = ConcurrentHashMap<String, Int>()

    private fun scope(c: TdApi.Chat) = when (val t = c.type) {
        is TdApi.ChatTypeSupergroup -> if (t.isChannel) "channel" else "group"
        is TdApi.ChatTypeBasicGroup -> "group"
        else -> "private"
    }

    private fun muted(c: TdApi.Chat): Boolean {
        val ns = c.notificationSettings ?: return false
        val muteFor = if (ns.useDefaultMuteFor) scopeMute[scope(c)] ?: 0 else ns.muteFor
        return muteFor > 0
    }

    /** A new incoming message: tell the notifications, unless the chat is muted (as Telegram does). */
    private fun incoming(m: TdApi.Message) {
        if (m.isOutgoing) return
        val c = chats[m.chatId] ?: return
        if (muted(c)) return
        val group = scope(c) == "group"
        emit(Event.NewMessage(
            chatId = m.chatId, messageId = m.id,
            chatTitle = c.title ?: "",
            sender = if (group) senderName(m) else "",
            text = contentText(m.content).replace('\n', ' '),
            date = m.date.toLong(), group = group, unread = c.unreadCount + 1,
        ))
    }

    /** Many chat updates arrive together (startup, new message): one list refresh for all of them. */
    private fun chatsChanged() {
        main.post {
            if (chatsPending) return@post
            chatsPending = true
            main.postDelayed({ chatsPending = false; emit(Event.ChatsChanged) }, 400)
        }
    }

    // ---- Requests ----

    /** Sends [f] and waits for the answer (off the main thread). Telegram errors become [TelegramException]. */
    private fun call(f: TdApi.Function<*>, timeoutS: Long = 30): TdApi.Object {
        val c = client ?: throw TelegramException(ctx.getString(app.paperkit.R.string.paper_error))
        val latch = CountDownLatch(1)
        var result: TdApi.Object? = null
        c.send(f, { result = it; latch.countDown() }, { result = TdApi.Error(500, it.message ?: ""); latch.countDown() })
        if (!latch.await(timeoutS, TimeUnit.SECONDS)) throw TelegramException(ctx.getString(app.paperkit.R.string.paper_error))
        val r = result
        if (r is TdApi.Error) throw TelegramException(readable(r))
        return r!!
    }

    private fun fire(f: TdApi.Function<*>) { client?.send(f, null) }

    private fun readable(e: TdApi.Error): String = when {
        "PHONE_NUMBER_INVALID" in e.message -> ctx.getString(R.string.err_phone)
        "PHONE_CODE_INVALID" in e.message || "CODE_INVALID" in e.message -> ctx.getString(R.string.err_code)
        "PHONE_CODE_EXPIRED" in e.message -> ctx.getString(R.string.err_code_expired)
        "PASSWORD_HASH_INVALID" in e.message -> ctx.getString(R.string.err_password)
        "FLOOD" in e.message || e.code == 429 -> ctx.getString(R.string.err_flood)
        "API_ID" in e.message -> ctx.getString(R.string.login_no_keys)
        else -> e.message
    }

    // ---- Login ----

    override fun sendPhone(phone: String) {
        val settings = TdApi.PhoneNumberAuthenticationSettings(false, false, false, false, false, null, emptyArray())
        call(TdApi.SetAuthenticationPhoneNumber(phone, settings))
    }

    override fun sendCode(code: String) { call(TdApi.CheckAuthenticationCode(code)) }
    override fun sendPassword(password: String) { call(TdApi.CheckAuthenticationPassword(password)) }
    override fun sendEmail(email: String) { call(TdApi.SetAuthenticationEmailAddress(email)) }
    override fun sendEmailCode(code: String) { call(TdApi.CheckAuthenticationEmailCode(TdApi.EmailAddressAuthenticationCode(code))) }
    override fun logOut() { call(TdApi.LogOut()) }

    private fun onAuth(s: TdApi.AuthorizationState) {
        val next: Auth? = when (s) {
            is TdApi.AuthorizationStateWaitTdlibParameters -> {
                val dir = File(ctx.filesDir, "tdlib")
                fire(TdApi.SetTdlibParameters(
                    false, dir.absolutePath, File(dir, "files").absolutePath, ByteArray(0),
                    true, true, true, false,
                    BuildConfig.TELEGRAM_API_ID, BuildConfig.TELEGRAM_API_HASH,
                    Locale.getDefault().language, Build.MANUFACTURER + " " + Build.MODEL,
                    "Android " + Build.VERSION.RELEASE, BuildConfig.VERSION_NAME))
                null
            }
            is TdApi.AuthorizationStateWaitPhoneNumber -> Auth.WaitPhone
            is TdApi.AuthorizationStateWaitCode -> {
                val info = s.codeInfo
                val via = when (info.type) {
                    is TdApi.AuthenticationCodeTypeTelegramMessage -> CodeVia.APP
                    is TdApi.AuthenticationCodeTypeSms, is TdApi.AuthenticationCodeTypeSmsWord,
                    is TdApi.AuthenticationCodeTypeSmsPhrase -> CodeVia.SMS
                    is TdApi.AuthenticationCodeTypeCall -> CodeVia.CALL
                    else -> CodeVia.OTHER
                }
                Auth.WaitCode(info.phoneNumber, via, (info.type as? TdApi.AuthenticationCodeTypeTelegramMessage)?.length ?: 0)
            }
            is TdApi.AuthorizationStateWaitPassword -> Auth.WaitPassword(s.passwordHint ?: "")
            is TdApi.AuthorizationStateWaitEmailAddress -> Auth.WaitEmail
            is TdApi.AuthorizationStateWaitEmailCode -> Auth.WaitEmailCode(s.codeInfo.emailAddressPattern)
            is TdApi.AuthorizationStateWaitRegistration -> Auth.Unsupported(ctx.getString(R.string.unsupported_signup))
            is TdApi.AuthorizationStateWaitOtherDeviceConfirmation -> Auth.Unsupported(ctx.getString(R.string.unsupported_qr))
            is TdApi.AuthorizationStateWaitPremiumPurchase -> Auth.Unsupported(ctx.getString(R.string.unsupported_premium))
            is TdApi.AuthorizationStateReady -> {
                client?.send(TdApi.GetMe()) { (it as? TdApi.User)?.let { u -> myId = u.id; chatsChanged() } }
                Auth.Ready
            }
            is TdApi.AuthorizationStateLoggingOut, is TdApi.AuthorizationStateClosing -> Auth.LoggingOut
            is TdApi.AuthorizationStateClosed -> {
                // After "Esci" TDLib closes: start a fresh instance, which asks for a phone number again.
                chats.clear(); users.clear(); basicGroups.clear(); supergroups.clear()
                allChatsLoaded = false
                allArchiveLoaded = false
                myId = 0
                client = null
                main.post { start() }
                Auth.Starting
            }
            else -> null
        }
        if (next != null && next != auth) {
            auth = next
            emit(Event.AuthChanged(next))
        }
    }

    // ---- Updates ----

    private fun onUpdate(o: TdApi.Object) {
        when (o) {
            is TdApi.UpdateAuthorizationState -> onAuth(o.authorizationState)
            is TdApi.UpdateNewChat -> { synchronized(lock) { chats[o.chat.id] = o.chat }; chatsChanged() }
            is TdApi.UpdateChatTitle -> edit(o.chatId) { it.title = o.title }
            is TdApi.UpdateChatPermissions -> edit(o.chatId) { it.permissions = o.permissions }
            is TdApi.UpdateChatLastMessage -> edit(o.chatId) { c ->
                c.lastMessage = o.lastMessage
                o.positions.forEach { setPosition(c, it) }
            }
            is TdApi.UpdateChatPosition -> edit(o.chatId) { setPosition(it, o.position) }
            is TdApi.UpdateChatReadInbox -> {
                edit(o.chatId) {
                    it.unreadCount = o.unreadCount
                    it.lastReadInboxMessageId = o.lastReadInboxMessageId
                }
                if (o.unreadCount == 0) emit(Event.ChatRead(o.chatId))
            }
            is TdApi.UpdateChatNotificationSettings -> edit(o.chatId) { it.notificationSettings = o.notificationSettings }
            is TdApi.UpdateScopeNotificationSettings -> scopeMute[when (o.scope) {
                is TdApi.NotificationSettingsScopeGroupChats -> "group"
                is TdApi.NotificationSettingsScopeChannelChats -> "channel"
                else -> "private"
            }] = o.notificationSettings.muteFor
            is TdApi.UpdateChatReadOutbox -> {
                edit(o.chatId) { it.lastReadOutboxMessageId = o.lastReadOutboxMessageId }
                emit(Event.MessagesChanged(o.chatId))
            }
            is TdApi.UpdateUser -> users[o.user.id] = o.user
            is TdApi.UpdateBasicGroup -> basicGroups[o.basicGroup.id] = o.basicGroup
            is TdApi.UpdateSupergroup -> supergroups[o.supergroup.id] = o.supergroup
            is TdApi.UpdateNewMessage -> { emit(Event.MessagesChanged(o.message.chatId)); incoming(o.message) }
            is TdApi.UpdateMessageSendSucceeded -> emit(Event.MessagesChanged(o.message.chatId))
            is TdApi.UpdateMessageSendFailed -> emit(Event.MessagesChanged(o.message.chatId))
            is TdApi.UpdateMessageContent -> emit(Event.MessagesChanged(o.chatId))
            is TdApi.UpdateMessageIsPinned -> emit(Event.MessagesChanged(o.chatId))
            is TdApi.UpdateMessageInteractionInfo -> emit(Event.MessagesChanged(o.chatId))
            is TdApi.UpdateCall -> emit(Event.CallChanged(callInfo(o.call)))
            is TdApi.UpdateNewCallSignalingData -> emit(Event.CallSignaling(o.callId, o.data))
            is TdApi.UpdateForumTopicInfo -> emit(Event.MessagesChanged(o.info.chatId))
            is TdApi.UpdateDeleteMessages -> if (o.isPermanent) emit(Event.MessagesChanged(o.chatId))
        }
    }

    private fun edit(chatId: Long, change: (TdApi.Chat) -> Unit) {
        synchronized(lock) { chats[chatId]?.let(change) }
        chatsChanged()
    }

    /** Keeps the chat's place in the main list and in the archive (folders are not used). */
    private fun setPosition(c: TdApi.Chat, p: TdApi.ChatPosition) {
        if (p.list !is TdApi.ChatListMain && p.list !is TdApi.ChatListArchive) return
        val others = c.positions.filter { it.list.javaClass != p.list.javaClass }
        c.positions = (if (p.order == 0L) others else others + p).toTypedArray()
    }

    private fun order(c: TdApi.Chat, archive: Boolean) = c.positions.firstOrNull {
        if (archive) it.list is TdApi.ChatListArchive else it.list is TdApi.ChatListMain
    }?.order ?: 0L

    // ---- Chats ----

    private fun known(archive: Boolean) = synchronized(lock) {
        chats.values.filter { order(it, archive) != 0L }
            .sortedWith(compareByDescending<TdApi.Chat> { order(it, archive) }.thenByDescending { it.id })
    }

    private fun loaded(archive: Boolean) = if (archive) allArchiveLoaded else allChatsLoaded

    override fun chats(offset: Int, limit: Int, archive: Boolean): ChatPage {
        var list = known(archive)
        var tries = 0
        while (list.size < offset + limit && !loaded(archive) && tries++ < 5) {
            try {
                call(TdApi.LoadChats(if (archive) TdApi.ChatListArchive() else TdApi.ChatListMain(), maxOf(limit, 20)))
            } catch (e: TelegramException) {
                // 404: every chat is already known
                if (archive) allArchiveLoaded = true else allChatsLoaded = true
            }
            list = known(archive)
        }
        val page = list.drop(offset).take(limit).map { convert(it) }
        return ChatPage(page, list.size, loaded(archive))
    }

    override fun archivedCount(): Int {
        if (!allArchiveLoaded) runCatching { call(TdApi.LoadChats(TdApi.ChatListArchive(), 100)) }.onFailure { allArchiveLoaded = true }
        return known(true).size
    }

    override fun archive(chatId: Long, archived: Boolean) {
        call(TdApi.AddChatToList(chatId, if (archived) TdApi.ChatListArchive() else TdApi.ChatListMain()))
    }

    override fun mute(chatId: Long, seconds: Int) {
        val c = chats[chatId] ?: call(TdApi.GetChat(chatId)) as TdApi.Chat
        val ns = c.notificationSettings
        ns.useDefaultMuteFor = false
        ns.muteFor = seconds
        call(TdApi.SetChatNotificationSettings(chatId, ns))
    }

    private fun muteLeft(c: TdApi.Chat): Int {
        val ns = c.notificationSettings ?: return 0
        return if (ns.useDefaultMuteFor) scopeMute[scope(c)] ?: 0 else ns.muteFor
    }

    override fun chat(chatId: Long): Chat? {
        val c = chats[chatId] ?: (runCatching { call(TdApi.GetChat(chatId)) as TdApi.Chat }.getOrNull() ?: return null)
        return convert(c)
    }

    private fun user(id: Long): TdApi.User? =
        users[id] ?: runCatching { (call(TdApi.GetUser(id)) as TdApi.User).also { users[id] = it } }.getOrNull()

    private fun convert(c: TdApi.Chat): Chat = synchronized(lock) {
        val type = c.type
        var members = 0
        var status = ""
        var canWrite = c.permissions?.canSendBasicMessages ?: true
        var forum = false
        var admin = false
        val kind = when (type) {
            is TdApi.ChatTypePrivate, is TdApi.ChatTypeSecret -> {
                val uid = (type as? TdApi.ChatTypePrivate)?.userId ?: (type as TdApi.ChatTypeSecret).userId
                val u = users[uid]
                canWrite = u?.type !is TdApi.UserTypeDeleted
                status = statusText(u)
                when {
                    uid == myId -> ChatKind.SAVED
                    u?.type is TdApi.UserTypeBot -> ChatKind.BOT
                    else -> ChatKind.PRIVATE
                }
            }
            is TdApi.ChatTypeBasicGroup -> {
                val g = basicGroups[type.basicGroupId]
                members = g?.memberCount ?: 0
                admin = g?.status is TdApi.ChatMemberStatusCreator || g?.status is TdApi.ChatMemberStatusAdministrator
                ChatKind.GROUP
            }
            is TdApi.ChatTypeSupergroup -> {
                val sg = supergroups[type.supergroupId]
                members = sg?.memberCount ?: 0
                forum = sg?.isForum == true && !type.isChannel
                admin = sg?.status is TdApi.ChatMemberStatusCreator || sg?.status is TdApi.ChatMemberStatusAdministrator
                if (type.isChannel) {
                    val st = sg?.status
                    canWrite = st is TdApi.ChatMemberStatusCreator ||
                        (st is TdApi.ChatMemberStatusAdministrator && st.rights.canPostMessages)
                    ChatKind.CHANNEL
                } else ChatKind.GROUP
            }
            else -> ChatKind.PRIVATE
        }
        val last = c.lastMessage
        val sender = if (last != null && !last.isOutgoing && kind == ChatKind.GROUP) senderName(last, short = true) else ""
        Chat(
            id = c.id,
            title = when {
                kind == ChatKind.SAVED -> ctx.getString(R.string.kind_saved)
                c.title.isNullOrBlank() -> ctx.getString(R.string.deleted_account)
                else -> c.title
            },
            kind = kind,
            lastText = last?.let { contentText(it.content).replace('\n', ' ') } ?: "",
            lastDate = last?.date?.toLong() ?: 0L,
            lastOutgoing = last?.isOutgoing ?: false,
            lastSender = sender,
            unread = c.unreadCount,
            members = members,
            status = status,
            lastReadOutboxId = c.lastReadOutboxMessageId,
            canWrite = canWrite,
            archived = order(c, true) != 0L,
            mutedFor = muteLeft(c),
            forum = forum,
            admin = admin,
        )
    }

    private fun statusText(u: TdApi.User?): String = when (val s = u?.status) {
        is TdApi.UserStatusOnline -> ctx.getString(R.string.status_online)
        is TdApi.UserStatusOffline -> {
            val t = s.wasOnline.toLong()
            if (Dates.sameDay(t, Dates.now() / 1000)) ctx.getString(R.string.status_seen_at, Dates.time(t))
            else ctx.getString(R.string.status_seen_on, Dates.short(ctx, t))
        }
        is TdApi.UserStatusRecently -> ctx.getString(R.string.status_recently)
        is TdApi.UserStatusLastWeek -> ctx.getString(R.string.status_week)
        is TdApi.UserStatusLastMonth -> ctx.getString(R.string.status_month)
        else -> ""
    }

    private fun senderName(m: TdApi.Message, short: Boolean = false): String = when (val s = m.senderId) {
        is TdApi.MessageSenderUser -> user(s.userId)?.let { u ->
            if (short || u.lastName.isNullOrBlank()) u.firstName else u.firstName + " " + u.lastName
        } ?: ""
        is TdApi.MessageSenderChat -> chats[s.chatId]?.title ?: ""
        else -> ""
    }

    // ---- Messages ----

    override fun history(chatId: Long, fromMessageId: Long, limit: Int, topicId: Int): List<Message> {
        val out = mutableListOf<TdApi.Message>()
        var from = fromMessageId
        var tries = 0
        // TDLib may answer with only what it has locally (often a single message): ask again until the page is full
        // or Telegram returns nothing, which is the only real "no older messages".
        while (out.size < limit && tries++ < 20) {
            val r = call(if (topicId != 0) TdApi.GetForumTopicHistory(chatId, topicId, from, 0, limit - out.size)
                else TdApi.GetChatHistory(chatId, from, 0, limit - out.size, false)) as TdApi.Messages
            val batch = r.messages.filterNotNull().filter { m -> out.none { it.id == m.id } }
            if (batch.isEmpty()) break
            out += batch
            from = batch.last().id
        }
        return out.map { message(chatId, it) }
    }

    private fun message(chatId: Long, m: TdApi.Message): Message {
        val chat = chats[chatId]
        val isGroup = chat?.type is TdApi.ChatTypeBasicGroup ||
            (chat?.type as? TdApi.ChatTypeSupergroup)?.isChannel == false
        val readUpTo = chat?.lastReadOutboxMessageId ?: 0
        return Message(
                id = m.id,
                chatId = chatId,
                date = m.date.toLong(),
                outgoing = m.isOutgoing,
                sender = if (isGroup && !m.isOutgoing) senderName(m) else "",
                text = contentText(m.content),
                sending = when (m.sendingState) {
                    is TdApi.MessageSendingStatePending -> Sending.PENDING
                    is TdApi.MessageSendingStateFailed -> Sending.FAILED
                    else -> Sending.SENT
                },
                read = m.isOutgoing && m.id <= readUpTo,
                edited = m.editDate > 0,
                media = media(m.content),
                senderId = (m.senderId as? TdApi.MessageSenderUser)?.userId ?: 0,
                pinned = m.isPinned,
                reactions = m.interactionInfo?.reactions?.reactions.orEmpty().mapNotNull { r ->
                    (r.type as? TdApi.ReactionTypeEmoji)?.let { Reaction(it.emoji, r.totalCount, r.isChosen) }
                },
                reply = quote(chatId, m),
            )
    }

    /** Quoted messages, kept: a page asks for the same ones again and again. */
    private val quotes = java.util.concurrent.ConcurrentHashMap<Long, ReplyQuote>()

    /** The message [m] answers (TDLib usually has it locally), or null. */
    private fun quote(chatId: Long, m: TdApi.Message): ReplyQuote? {
        val r = m.replyTo as? TdApi.MessageReplyToMessage ?: return null
        if (r.messageId == 0L) return null
        quotes[r.messageId]?.let { return it }
        val q = runCatching {
            if (r.chatId == chatId || r.chatId == 0L) {
                val original = call(TdApi.GetMessage(chatId, r.messageId)) as TdApi.Message
                ReplyQuote(r.messageId, if (original.isOutgoing) ctx.getString(R.string.you) else senderName(original),
                    contentText(original.content))
            } else ReplyQuote(r.messageId, chats[r.chatId]?.title ?: "", contentText(r.content))
        }.getOrElse { ReplyQuote(r.messageId, "", r.quote?.text?.text ?: ctx.getString(R.string.reply_unavailable)) }
        quotes[r.messageId] = q
        return q
    }

    override fun availableReactions(chatId: Long, messageId: Long): List<String> {
        val r = call(TdApi.GetMessageAvailableReactions(chatId, messageId, 8)) as TdApi.AvailableReactions
        return (r.topReactions + r.recentReactions + r.popularReactions).mapNotNull { (it.type as? TdApi.ReactionTypeEmoji)?.emoji }
            .distinct()
    }

    override fun react(chatId: Long, messageId: Long, emoji: String, add: Boolean) {
        val type = TdApi.ReactionTypeEmoji(emoji)
        call(if (add) TdApi.AddMessageReaction(chatId, messageId, type, false, true) else TdApi.RemoveMessageReaction(chatId, messageId, type))
    }

    override fun pin(chatId: Long, messageId: Long, pin: Boolean) {
        call(if (pin) TdApi.PinChatMessage(chatId, messageId, true, false) else TdApi.UnpinChatMessage(chatId, messageId))
    }

    override fun pinned(chatId: Long, topicId: Int): List<Message> = runCatching {
        val r = call(TdApi.SearchChatMessages(chatId, topic(topicId), "", null, 0, 0, 100, TdApi.SearchMessagesFilterPinned())) as TdApi.FoundChatMessages
        r.messages.map { message(chatId, it) }
    }.getOrDefault(emptyList())

    override fun sponsored(chatId: Long): List<Sponsored> {
        val r = runCatching { call(TdApi.GetChatSponsoredMessages(chatId)) as TdApi.SponsoredMessages }.getOrNull() ?: return emptyList()
        val list = r.messages.map { Sponsored(it.messageId, it.title ?: "", contentText(it.content), it.buttonText ?: "") }
        // They are shown on the newest page right away: report them as viewed, as the API terms ask.
        if (list.isNotEmpty()) fire(TdApi.ViewMessages(chatId, list.map { it.id }.toLongArray(), null, true))
        return list
    }

    private fun topic(topicId: Int): TdApi.MessageTopic? = if (topicId != 0) TdApi.MessageTopicForum(topicId) else null

    private fun replyTo(messageId: Long): TdApi.InputMessageReplyTo? =
        if (messageId != 0L) TdApi.InputMessageReplyToMessage(messageId, null, 0, "") else null

    override fun send(chatId: Long, text: String, topicId: Int, replyTo: Long) {
        val content = TdApi.InputMessageText(TdApi.FormattedText(text, emptyArray()), null, true)
        call(TdApi.SendMessage(chatId, topic(topicId), replyTo(replyTo), null, null, content))
    }

    override fun send(chatId: Long, out: Outgoing, topicId: Int, replyTo: Long) {
        fun local(path: String) = TdApi.InputFileLocal(path)
        fun caption(t: String) = TdApi.FormattedText(t, emptyArray())
        val content: TdApi.InputMessageContent = when (out) {
            is Outgoing.Photo -> TdApi.InputMessagePhoto(
                TdApi.InputPhoto(local(out.path), null, null, IntArray(0), out.width, out.height), caption(out.caption), false, null, false)
            is Outgoing.Video -> TdApi.InputMessageVideo(
                TdApi.InputVideo(local(out.path), null, null, 0, IntArray(0), out.duration, out.width, out.height, true),
                caption(out.caption), false, null, false)
            is Outgoing.Document -> TdApi.InputMessageDocument(TdApi.InputDocument(local(out.path), null, false), caption(out.caption))
            is Outgoing.Voice -> TdApi.InputMessageVoiceNote(TdApi.InputVoiceNote(local(out.path), out.duration, out.waveform), null, null)
            is Outgoing.VideoNote -> TdApi.InputMessageVideoNote(TdApi.InputVideoNote(local(out.path),
                out.thumbPath?.let { TdApi.InputThumbnail(local(it), 0, 0) }, out.duration, out.length), null)
            is Outgoing.Sticker -> TdApi.InputMessageSticker(
                TdApi.InputSticker(if (out.s.remoteId.isNotEmpty()) TdApi.InputFileRemote(out.s.remoteId) else TdApi.InputFileId(out.s.fileId),
                    null, out.s.width, out.s.height), out.s.emoji)
            is Outgoing.Poll -> TdApi.InputMessagePoll(caption(out.question),
                out.options.map { TdApi.InputPollOption(caption(it), null) }.toTypedArray(), null, null,
                out.anonymous, out.multiple, false, false, emptyArray(), false, false, TdApi.InputPollTypeRegular(false), 0, 0, false)
            is Outgoing.Location -> TdApi.InputMessageLocation(TdApi.Location(out.latitude, out.longitude, out.accuracy))
            is Outgoing.Contact -> TdApi.InputMessageContact(TdApi.Contact(out.phone, out.firstName, out.lastName, "", 0))
        }
        call(TdApi.SendMessage(chatId, topic(topicId), replyTo(replyTo), null, null, content))
    }

    override fun forward(fromChatId: Long, messageId: Long, toChatId: Long) {
        call(TdApi.ForwardMessages(toChatId, null, fromChatId, longArrayOf(messageId), null, false, false))
    }

    override fun vote(chatId: Long, messageId: Long, option: Int) {
        call(TdApi.SetPollAnswer(chatId, messageId, intArrayOf(option)))
    }

    override fun download(fileId: Int): String? {
        if (fileId == 0) return null
        val f = runCatching { call(TdApi.DownloadFile(fileId, 16, 0, 0, true), 120) as TdApi.File }.getOrNull() ?: return null
        return f.local.path.takeIf { f.local.isDownloadingCompleted && it.isNotEmpty() }
    }

    // ---- Profiles ----

    override fun profile(chatId: Long): Profile? {
        val c = chats[chatId] ?: runCatching { call(TdApi.GetChat(chatId)) as TdApi.Chat }.getOrNull() ?: return null
        return when (val t = c.type) {
            is TdApi.ChatTypePrivate -> userProfile(t.userId)?.copy(chatId = chatId)
            is TdApi.ChatTypeSecret -> userProfile(t.userId)?.copy(chatId = chatId)
            is TdApi.ChatTypeBasicGroup -> {
                val info = runCatching { call(TdApi.GetBasicGroupFullInfo(t.basicGroupId)) as TdApi.BasicGroupFullInfo }.getOrNull()
                val n = basicGroups[t.basicGroupId]?.memberCount ?: 0
                val st = basicGroups[t.basicGroupId]?.status
                Profile(c.title, ctx.getString(R.string.kind_group, n), ChatKind.GROUP,
                    bio = info?.description ?: "", photoFileId = c.photo?.small?.id ?: 0, chatId = chatId,
                    admin = st is TdApi.ChatMemberStatusCreator || st is TdApi.ChatMemberStatusAdministrator)
            }
            is TdApi.ChatTypeSupergroup -> {
                val info = runCatching { call(TdApi.GetSupergroupFullInfo(t.supergroupId)) as TdApi.SupergroupFullInfo }.getOrNull()
                val sg = supergroups[t.supergroupId]
                val n = info?.memberCount ?: sg?.memberCount ?: 0
                val name = sg?.usernames?.editableUsername ?: ""
                Profile(c.title,
                    ctx.getString(if (t.isChannel) R.string.kind_channel else R.string.kind_group, n),
                    if (t.isChannel) ChatKind.CHANNEL else ChatKind.GROUP,
                    username = if (name.isNotEmpty()) "@$name" else "",
                    link = if (name.isNotEmpty()) "t.me/$name" else "",
                    bio = info?.description ?: "", photoFileId = c.photo?.small?.id ?: 0, chatId = chatId,
                    forum = sg?.isForum == true,
                    admin = sg?.status is TdApi.ChatMemberStatusCreator || sg?.status is TdApi.ChatMemberStatusAdministrator)
            }
            else -> null
        }
    }

    override fun userProfile(userId: Long): Profile? {
        val u = runCatching { (call(TdApi.GetUser(userId)) as TdApi.User).also { users[userId] = it } }.getOrNull() ?: return null
        val full = runCatching { call(TdApi.GetUserFullInfo(userId)) as TdApi.UserFullInfo }.getOrNull()
        val name = listOf(u.firstName, u.lastName).filter { !it.isNullOrBlank() }.joinToString(" ")
            .ifEmpty { ctx.getString(R.string.deleted_account) }
        val b = full?.birthdate
        val kind = when {
            userId == myId -> ChatKind.SAVED
            u.type is TdApi.UserTypeBot -> ChatKind.BOT
            else -> ChatKind.PRIVATE
        }
        val user = u.usernames?.editableUsername ?: ""
        return Profile(
            title = name,
            subtitle = if (kind == ChatKind.BOT) ctx.getString(R.string.kind_bot) else statusText(u),
            kind = kind,
            phone = u.phoneNumber?.takeIf { it.isNotEmpty() }?.let { "+$it" } ?: "",
            username = if (user.isNotEmpty()) "@$user" else "",
            bio = full?.bio?.text ?: "",
            birthday = if (b != null && b.day > 0) listOf(b.day, b.month, b.year).filter { it > 0 }.joinToString("/") else "",
            link = if (user.isNotEmpty()) "t.me/$user" else "",
            photoFileId = u.profilePhoto?.small?.id ?: 0,
            userId = userId,
            commonGroups = full?.groupInCommonCount ?: 0,
        )
    }

    override fun privateChat(userId: Long): Chat? =
        runCatching { (call(TdApi.CreatePrivateChat(userId, false)) as TdApi.Chat).also { chats.putIfAbsent(it.id, it) } }
            .getOrNull()?.let { convert(chats[it.id] ?: it) }

    // ---- My profile ----

    override fun me(): MyProfile {
        val u = call(TdApi.GetMe()) as TdApi.User
        users[u.id] = u
        myId = u.id
        val full = runCatching { call(TdApi.GetUserFullInfo(u.id)) as TdApi.UserFullInfo }.getOrNull()
        val b = full?.birthdate
        val statusId = (u.emojiStatus?.type as? TdApi.EmojiStatusTypeCustomEmoji)?.customEmojiId
        return MyProfile(
            userId = u.id,
            firstName = u.firstName ?: "", lastName = u.lastName ?: "",
            phone = u.phoneNumber?.takeIf { it.isNotEmpty() }?.let { "+$it" } ?: "",
            username = u.usernames?.editableUsername ?: "",
            bio = full?.bio?.text ?: "",
            birthday = b?.takeIf { it.day > 0 }?.let { Birthday(it.day, it.month, it.year) },
            photoFileId = u.profilePhoto?.small?.id ?: 0,
            premium = u.isPremium,
            status = statusId?.let { customEmojis(longArrayOf(it)).firstOrNull() },
            statusUntil = u.emojiStatus?.expirationDate?.toLong() ?: 0,
        )
    }

    override fun setName(first: String, last: String) { call(TdApi.SetName(first, last)) }
    override fun setBio(bio: String) { call(TdApi.SetBio(bio)) }
    override fun setUsername(username: String) { call(TdApi.SetUsername(username.removePrefix("@"))) }
    override fun setBirthday(b: Birthday?) { call(TdApi.SetBirthdate(b?.let { TdApi.Birthdate(it.day, it.month, it.year) })) }
    override fun setPhoto(path: String) {
        call(TdApi.SetProfilePhoto(TdApi.InputChatPhotoStatic(TdApi.InputFileLocal(path)), false), 120)
    }

    private fun customEmojis(ids: LongArray): List<EmojiChoice> {
        if (ids.isEmpty()) return emptyList()
        val r = runCatching { call(TdApi.GetCustomEmojiStickers(ids)) as TdApi.Stickers }.getOrNull() ?: return emptyList()
        return r.stickers.mapNotNull { st ->
            val id = (st.fullType as? TdApi.StickerFullTypeCustomEmoji)?.customEmojiId ?: return@mapNotNull null
            EmojiChoice(id, sticker(st))
        }
    }

    override fun emojiStatuses(): List<EmojiChoice> {
        val recent = runCatching { (call(TdApi.GetRecentEmojiStatuses()) as TdApi.EmojiStatuses).emojiStatuses
            .mapNotNull { (it.type as? TdApi.EmojiStatusTypeCustomEmoji)?.customEmojiId } }.getOrDefault(emptyList())
        val defaults = runCatching { (call(TdApi.GetDefaultEmojiStatuses()) as TdApi.EmojiStatusCustomEmojis).customEmojiIds.toList() }
            .getOrDefault(emptyList())
        val themed = runCatching { (call(TdApi.GetThemedEmojiStatuses()) as TdApi.EmojiStatusCustomEmojis).customEmojiIds.toList() }
            .getOrDefault(emptyList())
        val ids = (recent + defaults + themed).distinct().take(120)
        // Asked in batches: Telegram limits how many custom emoji come back at once.
        return ids.chunked(50).flatMap { customEmojis(it.toLongArray()) }
    }

    override fun setEmojiStatus(customEmojiId: Long?, seconds: Int) {
        val until = if (seconds > 0) (System.currentTimeMillis() / 1000 + seconds).toInt() else 0
        call(TdApi.SetEmojiStatus(customEmojiId?.let { TdApi.EmojiStatus(TdApi.EmojiStatusTypeCustomEmoji(it), until) }))
    }

    // ---- Calls ----

    private fun protocol(): TdApi.CallProtocol {
        // Same as Telegram X: layers 65–92 and the tgcalls versions this engine speaks (11.0.0 excluded, as there).
        val versions = runCatching { org.thunderdog.challegram.voip.TgCallsController.versions() }.getOrDefault(emptyArray())
            .filter { it != "11.0.0" }.toTypedArray()
        return TdApi.CallProtocol(true, true, 65, 92, versions)
    }

    override fun startCall(userId: Long) { call(TdApi.CreateCall(userId, protocol(), false)) }
    override fun acceptCall(callId: Int) { call(TdApi.AcceptCall(callId, protocol())) }
    override fun hangUp(callId: Int, durationSeconds: Int, connectionId: Long) {
        call(TdApi.DiscardCall(callId, false, "", durationSeconds, false, connectionId))
    }
    override fun sendCallSignaling(callId: Int, data: ByteArray) { fire(TdApi.SendCallSignalingData(callId, data)) }

    private fun callInfo(c: TdApi.Call): CallInfo {
        val u = user(c.userId)
        val name = u?.let { listOf(it.firstName, it.lastName).filter { s -> !s.isNullOrBlank() }.joinToString(" ") } ?: ""
        return when (val s = c.state) {
            is TdApi.CallStatePending -> CallInfo(c.id, c.userId, name, c.isOutgoing,
                if (!c.isOutgoing) CallPhase.INCOMING else if (s.isReceived) CallPhase.RINGING else CallPhase.REQUESTING)
            is TdApi.CallStateExchangingKeys -> CallInfo(c.id, c.userId, name, c.isOutgoing, CallPhase.CONNECTING)
            is TdApi.CallStateReady -> CallInfo(c.id, c.userId, name, c.isOutgoing, CallPhase.READY, s.emojis.toList(), s)
            is TdApi.CallStateHangingUp -> CallInfo(c.id, c.userId, name, c.isOutgoing, CallPhase.HANGING_UP)
            is TdApi.CallStateDiscarded -> CallInfo(c.id, c.userId, name, c.isOutgoing, CallPhase.ENDED, reason = when (s.reason) {
                is TdApi.CallDiscardReasonDeclined -> "declined"
                is TdApi.CallDiscardReasonMissed -> "missed"
                is TdApi.CallDiscardReasonDisconnected -> "disconnected"
                else -> "hungup"
            })
            is TdApi.CallStateError -> CallInfo(c.id, c.userId, name, c.isOutgoing, CallPhase.FAILED, reason = s.error.message)
            else -> CallInfo(c.id, c.userId, name, c.isOutgoing, CallPhase.CONNECTING)
        }
    }

    override fun findChat(query: String): Chat? {
        val q = query.trim()
        val c: TdApi.Chat? = if (q.startsWith("+") || q.all { it.isDigit() || it == ' ' }) {
            val u = call(TdApi.SearchUserByPhoneNumber(q.replace(" ", "").removePrefix("+"), false)) as TdApi.User
            users[u.id] = u
            call(TdApi.CreatePrivateChat(u.id, false)) as TdApi.Chat
        } else call(TdApi.SearchPublicChat(q.removePrefix("@").removePrefix("https://t.me/").removePrefix("t.me/"))) as TdApi.Chat
        return c?.let { chats.putIfAbsent(it.id, it); convert(chats[it.id] ?: it) }
    }

    // ---- Groups and topics ----

    override fun contacts(): List<Person> {
        val r = call(TdApi.GetContacts()) as TdApi.Users
        return r.userIds.toList().mapNotNull { id: Long -> user(id) }.map { u: TdApi.User ->
            Person(u.id, listOf(u.firstName, u.lastName).filter { !it.isNullOrBlank() }.joinToString(" "),
                u.phoneNumber?.takeIf { it.isNotEmpty() }?.let { "+$it" } ?: statusText(u))
        }.sortedBy { it.name.lowercase() }
    }

    override fun createGroup(title: String, userIds: List<Long>, topics: Boolean): Chat {
        val chat = if (topics) {
            // Topics need a supergroup ("forum"), as in Telegram.
            val c = call(TdApi.CreateNewSupergroupChat(title, true, false, "", null, 0, false)) as TdApi.Chat
            if (userIds.isNotEmpty()) call(TdApi.AddChatMembers(c.id, userIds.toLongArray()))
            c
        } else {
            val created = call(TdApi.CreateNewBasicGroupChat(userIds.toLongArray(), title, 0)) as TdApi.CreatedBasicGroupChat
            call(TdApi.GetChat(created.chatId)) as TdApi.Chat
        }
        chats.putIfAbsent(chat.id, chat)
        return convert(chats[chat.id] ?: chat)
    }

    override fun setTopics(chatId: Long, on: Boolean): Chat? {
        var c = chats[chatId] ?: call(TdApi.GetChat(chatId)) as TdApi.Chat
        if (c.type is TdApi.ChatTypeBasicGroup) {
            if (!on) return convert(c)
            c = call(TdApi.UpgradeBasicGroupChatToSupergroupChat(chatId)) as TdApi.Chat
        }
        val sg = c.type as? TdApi.ChatTypeSupergroup ?: return null
        call(TdApi.ToggleSupergroupIsForum(sg.supergroupId, on, false, false))
        runCatching { supergroups[sg.supergroupId] = call(TdApi.GetSupergroup(sg.supergroupId)) as TdApi.Supergroup }
        return convert(chats[c.id] ?: c)
    }

    override fun topics(chatId: Long): List<Topic> {
        val r = call(TdApi.GetForumTopics(chatId, "", 0, false, false, 0, 0, 0, 100)) as TdApi.ForumTopics
        return r.topics.map { t ->
            Topic(t.info.forumTopicId, t.info.name, t.lastMessage?.let { contentText(it.content).replace('\n', ' ') } ?: "",
                t.lastMessage?.date?.toLong() ?: 0, t.unreadCount, t.info.isClosed, t.info.isGeneral, t.isPinned, t.info.isOutgoing)
        }
    }

    override fun createTopic(chatId: Long, name: String): Topic {
        val info = call(TdApi.CreateForumTopic(chatId, name, false, TdApi.ForumTopicIcon(0x6FB9F0, 0))) as TdApi.ForumTopicInfo
        return Topic(info.forumTopicId, info.name, mine = true)
    }

    override fun renameTopic(chatId: Long, topicId: Int, name: String) { call(TdApi.EditForumTopic(chatId, topicId, name, false, 0)) }
    override fun closeTopic(chatId: Long, topicId: Int, closed: Boolean) { call(TdApi.ToggleForumTopicIsClosed(chatId, topicId, closed)) }
    override fun deleteTopic(chatId: Long, topicId: Int) { call(TdApi.DeleteForumTopic(chatId, topicId)) }

    // ---- Shared media ----

    private fun filter(kind: SharedKind): TdApi.SearchMessagesFilter = when (kind) {
        SharedKind.PHOTOS -> TdApi.SearchMessagesFilterPhotoAndVideo()
        SharedKind.FILES -> TdApi.SearchMessagesFilterDocument()
        SharedKind.LINKS -> TdApi.SearchMessagesFilterUrl()
        SharedKind.VOICE -> TdApi.SearchMessagesFilterVoiceNote()
        SharedKind.MUSIC -> TdApi.SearchMessagesFilterAudio()
        // Starred messages are kept by PaperChat itself (Stars), not by Telegram.
        SharedKind.STARRED -> TdApi.SearchMessagesFilterEmpty()
    }

    override fun sharedCount(chatId: Long, kind: SharedKind): Int =
        runCatching { (call(TdApi.GetChatMessageCount(chatId, null, filter(kind), false)) as TdApi.Count).count }.getOrDefault(0)

    override fun shared(chatId: Long, kind: SharedKind, fromMessageId: Long, limit: Int): SharedPage {
        val r = call(TdApi.SearchChatMessages(chatId, null, "", null, fromMessageId, 0, limit, filter(kind))) as TdApi.FoundChatMessages
        val items = r.messages.mapNotNull { sharedItem(it, kind) }
        val next = if (r.nextFromMessageId != 0L) r.nextFromMessageId else r.messages.lastOrNull()?.id ?: 0
        return SharedPage(items, if (r.messages.isEmpty()) 0 else next)
    }

    private fun sharedItem(m: TdApi.Message, kind: SharedKind): SharedItem? {
        val base = SharedItem(m.id, m.date.toLong(), kind)
        return when (val c = m.content) {
            is TdApi.MessagePhoto -> {
                val big = c.photo.sizes.filter { it.width <= 800 }.maxByOrNull { it.width } ?: c.photo.sizes.lastOrNull()
                val small = c.photo.sizes.filter { it.width >= 160 }.minByOrNull { it.width } ?: big
                base.copy(fileId = big?.photo?.id ?: 0, thumbFileId = small?.photo?.id ?: 0, title = c.caption?.text ?: "")
            }
            is TdApi.MessageVideo -> base.copy(fileId = c.video.video.id, thumbFileId = c.video.thumbnail?.file?.id ?: 0,
                video = true, duration = c.video.duration, title = c.caption?.text ?: "")
            is TdApi.MessageAnimation -> base.copy(fileId = c.animation.animation.id, thumbFileId = c.animation.thumbnail?.file?.id ?: 0,
                video = true, duration = c.animation.duration)
            is TdApi.MessageDocument -> base.copy(fileId = c.document.document.id, title = c.document.fileName ?: "",
                size = c.document.document.size, thumbFileId = c.document.thumbnail?.file?.id ?: 0)
            is TdApi.MessageVoiceNote -> base.copy(fileId = c.voiceNote.voice.id, duration = c.voiceNote.duration,
                title = if (m.isOutgoing) ctx.getString(R.string.you) else senderName(m))
            is TdApi.MessageAudio -> base.copy(fileId = c.audio.audio.id, duration = c.audio.duration, size = c.audio.audio.size,
                title = listOf(c.audio.performer, c.audio.title).filter { !it.isNullOrBlank() }.joinToString(" – ").ifEmpty { c.audio.fileName ?: "" })
            is TdApi.MessageText -> {
                val text = c.text.text
                val url = c.linkPreview?.url ?: c.text.entities.firstNotNullOfOrNull { e ->
                    when (val t = e.type) {
                        is TdApi.TextEntityTypeTextUrl -> t.url
                        is TdApi.TextEntityTypeUrl -> text.substring(e.offset, e.offset + e.length)
                        else -> null
                    }
                } ?: return null
                base.copy(url = url, title = c.linkPreview?.title?.takeIf { it.isNotBlank() } ?: url,
                    subtitle = c.linkPreview?.siteName?.takeIf { it.isNotBlank() } ?: text.replace('\n', ' '))
            }
            else -> null
        }
    }

    // ---- Stickers ----

    override fun stickerSets(): List<StickerSetInfo> {
        val r = runCatching { call(TdApi.GetInstalledStickerSets(TdApi.StickerTypeRegular())) as TdApi.StickerSets }.getOrNull()
        return r?.sets?.map { StickerSetInfo(it.id, it.title) } ?: emptyList()
    }

    override fun stickers(setId: Long): List<StickerInfo> =
        runCatching { (call(TdApi.GetStickerSet(setId)) as TdApi.StickerSet).stickers.map { sticker(it) } }.getOrDefault(emptyList())

    override fun recentStickers(): List<StickerInfo> =
        runCatching { (call(TdApi.GetRecentStickers(false)) as TdApi.Stickers).stickers.map { sticker(it) } }.getOrDefault(emptyList())

    private fun sticker(s: TdApi.Sticker) = StickerInfo(
        fileId = s.sticker.id,
        remoteId = s.sticker.remote?.id ?: "",
        format = when (s.format) {
            is TdApi.StickerFormatTgs -> StickerFormat.TGS
            is TdApi.StickerFormatWebm -> StickerFormat.WEBM
            else -> StickerFormat.WEBP
        },
        width = s.width, height = s.height, emoji = s.emoji ?: "",
        thumbFileId = s.thumbnail?.file?.id ?: 0,
    )

    /** Media of a message, for the bubbles; null for plain text and service messages. */
    private fun media(c: TdApi.MessageContent?): Media? = when (c) {
        is TdApi.MessagePhoto -> {
            // The size closest to the screen width: enough detail, little to download.
            val size = c.photo.sizes.filter { it.width <= 800 }.maxByOrNull { it.width } ?: c.photo.sizes.minByOrNull { it.width }
            size?.let { Media.Photo(it.photo.id, it.width, it.height, c.caption?.text ?: "") }
        }
        is TdApi.MessageSticker -> Media.Sticker(sticker(c.sticker))
        // A message with a single emoji: Telegram shows it as a big animated sticker.
        is TdApi.MessageAnimatedEmoji -> c.animatedEmoji?.sticker?.let { Media.Sticker(sticker(it)) }
        is TdApi.MessageVoiceNote -> Media.Voice(c.voiceNote.voice.id, c.voiceNote.duration)
        is TdApi.MessageVideoNote -> Media.VideoNote(c.videoNote.video.id, c.videoNote.thumbnail?.file?.id ?: 0, c.videoNote.duration)
        is TdApi.MessageVideo -> Media.Video(c.video.video.id, c.video.thumbnail?.file?.id ?: 0, c.video.duration,
            c.video.width, c.video.height, c.caption?.text ?: "")
        is TdApi.MessageAnimation -> Media.Video(c.animation.animation.id, c.animation.thumbnail?.file?.id ?: 0,
            c.animation.duration, c.animation.width, c.animation.height, c.caption?.text ?: "")
        is TdApi.MessageDocument -> Media.Document(c.document.document.id, c.document.fileName ?: "",
            c.document.document.size, c.caption?.text ?: "")
        is TdApi.MessageAudio -> Media.Document(c.audio.audio.id,
            listOf(c.audio.performer, c.audio.title).filter { !it.isNullOrBlank() }.joinToString(" – ").ifEmpty { c.audio.fileName ?: "" },
            c.audio.audio.size, c.caption?.text ?: "")
        is TdApi.MessageLocation -> Media.Location(c.location.latitude, c.location.longitude)
        is TdApi.MessagePoll -> Media.Poll(c.poll.question.text,
            c.poll.options.map { PollOption(it.text.text, it.votePercentage, it.isChosen) },
            c.poll.totalVoterCount, c.poll.isClosed, c.poll.allowsMultipleAnswers)
        is TdApi.MessageContact -> Media.Contact(
            listOf(c.contact.firstName, c.contact.lastName).filter { !it.isNullOrBlank() }.joinToString(" "),
            c.contact.phoneNumber?.let { if (it.startsWith("+") || it.isEmpty()) it else "+$it" } ?: "", c.contact.userId)
        else -> null
    }

    override fun open(chatId: Long) = fire(TdApi.OpenChat(chatId))
    override fun close(chatId: Long) = fire(TdApi.CloseChat(chatId))

    override fun markRead(chatId: Long, messageIds: List<Long>) =
        fire(TdApi.ViewMessages(chatId, messageIds.toLongArray(), TdApi.MessageSourceChatHistory(), true))

    /** Text of a message; media become placeholders like "[Foto] didascalia". */
    private fun contentText(c: TdApi.MessageContent?): String {
        fun with(placeholder: Int, caption: TdApi.FormattedText?) =
            ctx.getString(placeholder) + (caption?.text?.takeIf { it.isNotBlank() }?.let { " $it" } ?: "")
        return when (c) {
            null -> ""
            is TdApi.MessageText -> c.text.text
            is TdApi.MessagePhoto -> with(R.string.m_photo, c.caption)
            is TdApi.MessageVideo -> with(R.string.m_video, c.caption)
            is TdApi.MessageAnimation -> with(R.string.m_gif, c.caption)
            is TdApi.MessageAudio -> with(R.string.m_audio, c.caption)
            is TdApi.MessageVoiceNote -> with(R.string.m_voice, c.caption)
            is TdApi.MessageVideoNote -> ctx.getString(R.string.m_video_note)
            is TdApi.MessageSticker -> ctx.getString(R.string.m_sticker, c.sticker.emoji ?: "")
            is TdApi.MessageDocument -> ctx.getString(R.string.m_file, c.document.fileName ?: "") +
                (c.caption?.text?.takeIf { it.isNotBlank() }?.let { " $it" } ?: "")
            is TdApi.MessageLocation -> ctx.getString(R.string.m_location)
            is TdApi.MessageContact -> ctx.getString(R.string.m_contact, listOf(c.contact.firstName, c.contact.lastName).filter { !it.isNullOrBlank() }.joinToString(" "))
            is TdApi.MessagePoll -> ctx.getString(R.string.m_poll, c.poll.question.text)
            is TdApi.MessageCall -> ctx.getString(R.string.m_call)
            is TdApi.MessageAnimatedEmoji -> c.emoji ?: ""
            else -> {
                val n = c.javaClass.simpleName
                if (n.startsWith("MessageChat") || n.startsWith("MessageBasicGroup") || n.startsWith("MessageSupergroup") ||
                    n.startsWith("MessagePin") || n.startsWith("MessageScreenshot") || n.startsWith("MessageContactRegistered"))
                    ctx.getString(R.string.m_service) else ctx.getString(R.string.m_other)
            }
        }
    }
}
