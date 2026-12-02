package app.paperchat.data

/**
 * Everything PaperChat needs from Telegram. [TdTelegram] talks to TDLib;
 * tests use a fake with made-up chats (TDLib's native library cannot run under Robolectric).
 *
 * Blocking calls must run off the main thread (PaperActivity.async).
 * [listeners] may be called on any thread.
 */
interface Telegram {
    val auth: Auth
    /** The open screen and the notifications both follow Telegram's updates. */
    val listeners: Listeners

    fun start()

    // ---- Login ----
    fun sendPhone(phone: String)
    fun sendCode(code: String)
    fun sendPassword(password: String)
    fun sendEmail(email: String)
    fun sendEmailCode(code: String)
    fun logOut()

    // ---- Chats ----
    /** Main chat list (or the archive), newest first. Loads more from the server when [offset] + [limit] goes past what is known. */
    fun chats(offset: Int, limit: Int, archive: Boolean = false): ChatPage

    /** How many chats are in the archive (for the "Archivio" row). */
    fun archivedCount(): Int

    /** Moves a chat to the archive, or back to the main list. */
    fun archive(chatId: Long, archived: Boolean)

    /** Mutes a chat for [seconds] (0 = notifications on again, [MUTE_FOREVER] = always). */
    fun mute(chatId: Long, seconds: Int)

    fun chat(chatId: Long): Chat?

    /** Up to [limit] messages older than [fromMessageId] (0 = newest), newest first. [topicId] for a forum topic. */
    fun history(chatId: Long, fromMessageId: Long, limit: Int, topicId: Int = 0): List<Message>

    /** Sponsored messages Telegram wants shown in a channel (required by the API terms). */
    fun sponsored(chatId: Long): List<Sponsored>

    /** [replyTo]: the message this one answers (0 = none), as Telegram's "Rispondi". */
    fun send(chatId: Long, text: String, topicId: Int = 0, replyTo: Long = 0)

    /** Photos, videos, files, voice and round video messages, stickers, polls, locations, contacts. */
    fun send(chatId: Long, out: Outgoing, topicId: Int = 0, replyTo: Long = 0)

    /** Forwards a message to another chat, with "Inoltrato da …" as in Telegram. */
    fun forward(fromChatId: Long, messageId: Long, toChatId: Long)

    fun vote(chatId: Long, messageId: Long, option: Int)

    /** Emoji reactions this message accepts, most used first (Telegram's quick row). */
    fun availableReactions(chatId: Long, messageId: Long): List<String>
    /** Adds or removes my reaction [emoji]. */
    fun react(chatId: Long, messageId: Long, emoji: String, add: Boolean)

    /** Pins (or unpins) a message at the top of the chat, for everyone in it, as in Telegram. */
    fun pin(chatId: Long, messageId: Long, pin: Boolean)

    /** Pinned messages, newest first. */
    fun pinned(chatId: Long, topicId: Int = 0): List<Message>

    // ---- My profile ----
    fun me(): MyProfile
    fun setName(first: String, last: String)
    fun setBio(bio: String)
    fun setUsername(username: String)
    /** null removes the birthday. */
    fun setBirthday(b: Birthday?)
    /** New profile photo from a local image file. */
    fun setPhoto(path: String)

    /** Emoji statuses to choose from (Telegram Premium): id of the custom emoji and its sticker. */
    fun emojiStatuses(): List<EmojiChoice>
    /** Sets the status for [seconds] (0 = until changed); null [customEmojiId] removes it. */
    fun setEmojiStatus(customEmojiId: Long?, seconds: Int)

    // ---- Calls (audio, as Telegram X) ----
    /** Starts a call to [userId]; the progress arrives as [Event.CallChanged]. */
    fun startCall(userId: Long)
    fun acceptCall(callId: Int)
    /** Hangs up, declines or cancels. */
    fun hangUp(callId: Int, durationSeconds: Int, connectionId: Long)
    /** Data the call engines exchange through Telegram. */
    fun sendCallSignaling(callId: Int, data: ByteArray)

    /** Finds someone by @username or phone number and returns the chat with them. */
    fun findChat(query: String): Chat?

    // ---- Groups and topics ----
    /** Telegram contacts, to pick the members of a new group. */
    fun contacts(): List<Person>

    /** New group with [userIds]; with [topics] it is a forum (a supergroup with topics). Returns the new chat. */
    fun createGroup(title: String, userIds: List<Long>, topics: Boolean): Chat

    /** Turns topics on or off in a group (a basic group is upgraded first). Returns the chat, which may have a new id. */
    fun setTopics(chatId: Long, on: Boolean): Chat?

    fun topics(chatId: Long): List<Topic>
    fun createTopic(chatId: Long, name: String): Topic
    fun renameTopic(chatId: Long, topicId: Int, name: String)
    fun closeTopic(chatId: Long, topicId: Int, closed: Boolean)
    fun deleteTopic(chatId: Long, topicId: Int)

    /** Local path of a Telegram file, downloading it first if needed (blocking). */
    fun download(fileId: Int): String?

    // ---- Profiles ----
    /** Profile of a chat (private chat: the person; group or channel: its info). */
    fun profile(chatId: Long): Profile?
    fun userProfile(userId: Long): Profile?
    /** Private chat with a user (to write to someone seen in a group). */
    fun privateChat(userId: Long): Chat?

    // ---- Shared media (profile) ----
    /** How many items of [kind] the chat has (0 if unknown). */
    fun sharedCount(chatId: Long, kind: SharedKind): Int
    /** Up to [limit] items older than [fromMessageId] (0 = newest). */
    fun shared(chatId: Long, kind: SharedKind, fromMessageId: Long, limit: Int): SharedPage

    // ---- Stickers ----
    fun stickerSets(): List<StickerSetInfo>
    fun stickers(setId: Long): List<StickerInfo>
    fun recentStickers(): List<StickerInfo>

    /** The chat is on screen: Telegram marks what is shown as read. */
    fun open(chatId: Long)
    fun close(chatId: Long)
    fun markRead(chatId: Long, messageIds: List<Long>)
}

class Listeners {
    private val list = java.util.concurrent.CopyOnWriteArrayList<(Event) -> Unit>()
    fun add(l: (Event) -> Unit) { list += l }
    fun remove(l: (Event) -> Unit) { list -= l }
    fun emit(e: Event) = list.forEach { it(e) }
}

/** Where the login stands. */
sealed class Auth {
    data object Starting : Auth()
    data object WaitPhone : Auth()
    data class WaitCode(val phone: String, val via: CodeVia, val length: Int) : Auth()
    data class WaitPassword(val hint: String) : Auth()
    data object WaitEmail : Auth()
    data class WaitEmailCode(val pattern: String) : Auth()
    data object Ready : Auth()
    data object LoggingOut : Auth()
    /** A step that only the official app supports (e.g. sign-up of a new account). */
    data class Unsupported(val what: String) : Auth()
}

enum class CodeVia { APP, SMS, CALL, EMAIL, OTHER }

sealed class Event {
    data class AuthChanged(val auth: Auth) : Event()
    /** Something in the chat list changed (order, last message, unread count). */
    data object ChatsChanged : Event()
    /** New message, edit, delete or send status change in a chat. */
    data class MessagesChanged(val chatId: Long) : Event()
    /** A login step was refused (wrong code, wrong password…). */
    data class Error(val message: String) : Event()
    /** Someone wrote, in a chat that is not muted: worth a notification. */
    data class NewMessage(
        val chatId: Long, val messageId: Long, val chatTitle: String, val sender: String,
        val text: String, val date: Long, val group: Boolean, val unread: Int,
    ) : Event()
    /** Everything in the chat has been read (here or on another device): its notification can go. */
    data class ChatRead(val chatId: Long) : Event()
    /** A call started, rings, connects or ends. */
    data class CallChanged(val call: CallInfo) : Event()
    /** Data from the other side's call engine. */
    data class CallSignaling(val callId: Int, val data: ByteArray) : Event()
}

data class ChatPage(val chats: List<Chat>, val total: Int, val complete: Boolean)

enum class ChatKind { PRIVATE, GROUP, CHANNEL, BOT, SAVED }

data class Chat(
    val id: Long,
    val title: String,
    val kind: ChatKind,
    val lastText: String,
    /** Unix seconds of the last message, 0 if none. */
    val lastDate: Long,
    val lastOutgoing: Boolean,
    /** Who wrote the last message in a group (first name), empty otherwise. */
    val lastSender: String = "",
    val unread: Int,
    val members: Int = 0,
    /** "online", "ultimo accesso alle 12:30"… for private chats, empty otherwise. */
    val status: String = "",
    val lastReadOutboxId: Long = 0,
    val canWrite: Boolean = true,
    val archived: Boolean = false,
    /** Seconds of silence left (0 = notifications on; >= [MUTE_FOREVER_THRESHOLD] = always). */
    val mutedFor: Int = 0,
    /** A group with topics: opens on the list of topics, as in Telegram. */
    val forum: Boolean = false,
    /** Creator or administrator: can manage topics. */
    val admin: Boolean = false,
)

/** "Sempre": Telegram treats any mute longer than a year as forever. */
const val MUTE_FOREVER = Int.MAX_VALUE
const val MUTE_FOREVER_THRESHOLD = 366 * 24 * 3600

enum class CallPhase { REQUESTING, RINGING, INCOMING, CONNECTING, READY, HANGING_UP, ENDED, FAILED }

/** A call as TDLib reports it. [ready] is the TDLib CallStateReady (servers, key, protocol) for the engine. */
data class CallInfo(
    val id: Int,
    val userId: Long,
    val name: String,
    val outgoing: Boolean,
    val phase: CallPhase,
    /** The 4 emoji both sides see: if they match, the call is end-to-end encrypted. */
    val emojis: List<String> = emptyList(),
    val ready: Any? = null,
    /** Why it ended: "declined", "missed", "busy", "error: …". */
    val reason: String = "",
)

data class Birthday(val day: Int, val month: Int, val year: Int = 0) {
    override fun toString() = if (year > 0) "$day/$month/$year" else "$day/$month"
}

data class EmojiChoice(val customEmojiId: Long, val sticker: StickerInfo)

data class MyProfile(
    val userId: Long,
    val firstName: String,
    val lastName: String,
    val phone: String,
    val username: String,
    val bio: String,
    val birthday: Birthday?,
    val photoFileId: Int,
    val premium: Boolean,
    /** Current emoji status (Premium), or null. */
    val status: EmojiChoice?,
    /** Unix seconds when the status ends, 0 = until changed. */
    val statusUntil: Long = 0,
)

/** Someone in the contacts. */
data class Person(val userId: Long, val name: String, val subtitle: String)

/** A topic of a group with topics. */
data class Topic(
    val id: Int,
    val name: String,
    val lastText: String = "",
    val lastDate: Long = 0,
    val unread: Int = 0,
    val closed: Boolean = false,
    /** The "General" topic, always there. */
    val general: Boolean = false,
    val pinned: Boolean = false,
    val mine: Boolean = false,
)

enum class Sending { SENT, PENDING, FAILED }

data class Message(
    val id: Long,
    val chatId: Long,
    /** Unix seconds. */
    val date: Long,
    val outgoing: Boolean,
    /** Sender name in groups, empty for private chats and own messages. */
    val sender: String,
    /** Text, or a placeholder like "[Foto]" followed by the caption. */
    val text: String,
    val sending: Sending = Sending.SENT,
    val read: Boolean = false,
    val edited: Boolean = false,
    /** Photo, sticker, voice… (null for plain text); [text] then holds the caption or a placeholder. */
    val media: Media? = null,
    /** User who wrote it (0 for channels): tapping the name opens their profile. */
    val senderId: Long = 0,
    /** Pinned at the top of the chat. */
    val pinned: Boolean = false,
    /** Emoji reactions under the bubble. */
    val reactions: List<Reaction> = emptyList(),
    /** The message this one answers, shown as a quote on top of the bubble. */
    val reply: ReplyQuote? = null,
)

/** The quoted message of a reply: who wrote it and its text (or a placeholder like "[Foto]"). */
data class ReplyQuote(val messageId: Long, val sender: String, val text: String)

data class Reaction(val emoji: String, val count: Int, val chosen: Boolean)

/** What a message carries besides text. File ids are TDLib ids, resolved with [Telegram.download]. */
sealed class Media {
    data class Photo(val fileId: Int, val width: Int, val height: Int, val caption: String) : Media()
    data class Sticker(val s: StickerInfo) : Media()
    data class Voice(val fileId: Int, val duration: Int) : Media()
    data class VideoNote(val fileId: Int, val thumbFileId: Int, val duration: Int) : Media()
    data class Video(val fileId: Int, val thumbFileId: Int, val duration: Int, val width: Int, val height: Int, val caption: String) : Media()
    data class Document(val fileId: Int, val name: String, val size: Long, val caption: String) : Media()
    data class Location(val latitude: Double, val longitude: Double) : Media()
    data class Poll(val question: String, val options: List<PollOption>, val total: Int, val closed: Boolean, val multiple: Boolean) : Media()
    data class Contact(val name: String, val phone: String, val userId: Long) : Media()
}

data class PollOption(val text: String, val percent: Int, val chosen: Boolean)

enum class StickerFormat { WEBP, TGS, WEBM }

data class StickerInfo(
    val fileId: Int,
    /** Remote id: lets us send the same sticker without uploading it again. */
    val remoteId: String,
    val format: StickerFormat,
    val width: Int,
    val height: Int,
    val emoji: String,
    /** Static preview (0 if none). */
    val thumbFileId: Int = 0,
)

data class StickerSetInfo(val id: Long, val title: String)

/** The tabs of the profile: as Telegram's (photos and videos, files, links, voice, music), plus the starred messages. */
enum class SharedKind { PHOTOS, FILES, LINKS, VOICE, MUSIC, STARRED }

data class SharedItem(
    val messageId: Long,
    val date: Long,
    val kind: SharedKind,
    val title: String = "",
    val subtitle: String = "",
    /** The file itself (photo at screen size, document, voice, song, video). */
    val fileId: Int = 0,
    /** Small preview for the grid. */
    val thumbFileId: Int = 0,
    val url: String = "",
    val video: Boolean = false,
    val duration: Int = 0,
    val size: Long = 0,
)

data class SharedPage(val items: List<SharedItem>, val nextFrom: Long)

/** Something to send that is not plain text. Paths are local files (the app's cache). */
sealed class Outgoing {
    data class Photo(val path: String, val width: Int, val height: Int, val caption: String) : Outgoing()
    data class Video(val path: String, val duration: Int, val width: Int, val height: Int, val caption: String) : Outgoing()
    data class Document(val path: String, val caption: String) : Outgoing()
    data class Voice(val path: String, val duration: Int, val waveform: ByteArray) : Outgoing()
    data class VideoNote(val path: String, val duration: Int, val length: Int, val thumbPath: String?) : Outgoing()
    data class Sticker(val s: StickerInfo) : Outgoing()
    data class Poll(val question: String, val options: List<String>, val anonymous: Boolean, val multiple: Boolean) : Outgoing()
    data class Location(val latitude: Double, val longitude: Double, val accuracy: Double) : Outgoing()
    data class Contact(val firstName: String, val lastName: String, val phone: String) : Outgoing()
}

/** What the profile screen shows: person, group or channel. Empty strings are not shown. */
data class Profile(
    val title: String,
    /** "online", "ultimo accesso…", "Gruppo · 14 membri"… */
    val subtitle: String,
    val kind: ChatKind,
    val phone: String = "",
    val username: String = "",
    val bio: String = "",
    val birthday: String = "",
    val link: String = "",
    val photoFileId: Int = 0,
    val userId: Long = 0,
    val chatId: Long = 0,
    val commonGroups: Int = 0,
    /** Groups: topics are on, and the user can turn them on or off. */
    val forum: Boolean = false,
    val admin: Boolean = false,
)

data class Sponsored(val id: Long, val title: String, val text: String, val button: String)
