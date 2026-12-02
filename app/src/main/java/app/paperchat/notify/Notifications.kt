package app.paperchat.notify

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Person
import android.app.Service
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import app.paperchat.Backend
import app.paperchat.MainActivity
import app.paperchat.R
import app.paperchat.data.Event
import app.paperchat.data.Telegram
import app.paperkit.Prefs

/**
 * Notifications without Google Play Services: TDLib stays connected (always, or every 15 minutes)
 * and every new message in a chat that is not muted becomes a notification, one per chat, like Telegram.
 * They show on the lock screen and give the app icon its badge (the launcher counts them).
 */
object Notifier {
    /** Silent channel: PaperChat plays its own sounds (one per chat), the channel only shows. */
    const val CHANNEL_MESSAGES = "messages_v2"
    private const val OLD_CHANNEL = "messages"
    const val CHANNEL_SERVICE = "connection"
    const val EXTRA_CHAT = "chat_id"
    private const val MAX_LINES = 6

    private data class Line(val sender: String, val text: String, val time: Long)

    private var attachedTo: Telegram? = null
    private lateinit var app: Context
    private val main = Handler(Looper.getMainLooper())
    private val lines = mutableMapOf<Long, MutableList<Line>>()

    /** The chat on screen right now (no notification for it), 0 when none or the app is in the background. */
    @Volatile var visibleChat = 0L

    fun attach(context: Context, tg: Telegram) {
        if (attachedTo === tg) return
        app = context.applicationContext
        attachedTo = tg
        channels(app)
        tg.listeners.add { e -> main.post { onEvent(e) } }
    }

    fun channels(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.deleteNotificationChannel(OLD_CHANNEL)
        // v2 played its own sound on a silent channel: the Kompakt's lock screen hides silent notifications.
        nm.deleteNotificationChannel("messages_v2")
        // msg_<sound> vibrated with the system's short pattern, often not felt: PaperChat now vibrates by itself
        // (setting "Vibrazione"), so the channels are msg2_<sound>, without vibration. Same sounds.
        nm.notificationChannels.filter { it.id.startsWith("msg_") }.forEach { nm.deleteNotificationChannel(it.id) }
        // The system plays PaperChat's sound files: allow it to read them (grants do not survive a restart).
        SoundSynth.IDS.forEach { grantSound(context, it) }
        nm.createNotificationChannel(NotificationChannel(CHANNEL_SERVICE, context.getString(R.string.channel_connection),
            NotificationManager.IMPORTANCE_MIN).apply { setShowBadge(false) })
    }

    private fun onEvent(e: Event) {
        when (e) {
            is Event.NewMessage -> if (NotifyMode.get(app) != NotifyMode.OFF && e.chatId != visibleChat) show(e)
            is Event.ChatRead -> cancel(e.chatId)
            else -> Unit
        }
    }

    fun id(chatId: Long) = (chatId xor (chatId ushr 32)).toInt()

    /** content:// address of a PaperChat sound for the system (null if the file cannot be shared). */
    private fun soundUri(context: Context, soundId: String): android.net.Uri? = runCatching {
        androidx.core.content.FileProvider.getUriForFile(context, MainActivity.FILES_AUTHORITY,
            SoundPlayer.file(context, soundId).canonicalFile)
    }.getOrNull()

    private fun grantSound(context: Context, soundId: String) {
        val uri = soundUri(context, soundId) ?: return
        listOf("com.android.systemui", "android").forEach {
            runCatching { context.grantUriPermission(it, uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        }
    }

    /**
     * One channel per message sound, as Telegram does: the system plays the sound, so the notification is a real
     * alert (lock screen, silent mode, Do Not Disturb handled by Android).
     */
    fun channelFor(context: Context, soundId: String): String {
        val id = "msg2_$soundId"
        val nm = context.getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(id) != null) return id
        val attrs = android.media.AudioAttributes.Builder()
            .setUsage(android.media.AudioAttributes.USAGE_NOTIFICATION_COMMUNICATION_INSTANT)
            .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
        nm.createNotificationChannel(NotificationChannel(id,
            context.getString(R.string.channel_messages) + " · " + SoundPlayer.label(context, soundId),
            NotificationManager.IMPORTANCE_HIGH).apply {
            setShowBadge(true)
            lockscreenVisibility = Notification.VISIBILITY_PRIVATE
            enableVibration(false)
            when (soundId) {
                SoundPlayer.NONE -> setSound(null, null)
                SoundPlayer.SYSTEM -> setSound(android.provider.Settings.System.DEFAULT_NOTIFICATION_URI, attrs)
                else -> {
                    grantSound(context, soundId)
                    // If PaperChat's file cannot be shared, the phone's own notification sound.
                    setSound(soundUri(context, soundId) ?: android.provider.Settings.System.DEFAULT_NOTIFICATION_URI, attrs)
                }
            }
        })
        return id
    }

    fun cancel(chatId: Long) {
        if (!::app.isInitialized) return
        lines.remove(chatId)
        app.getSystemService(NotificationManager::class.java).cancel(id(chatId))
    }

    fun show(e: Event.NewMessage) {
        val list = lines.getOrPut(e.chatId) { mutableListOf() }
        list += Line(e.sender, e.text, e.date * 1000)
        while (list.size > MAX_LINES) list.removeAt(0)

        val me = Person.Builder().setName(app.getString(R.string.you)).build()
        val style = Notification.MessagingStyle(me).apply {
            if (e.group) { conversationTitle = e.chatTitle; isGroupConversation = true }
            list.forEach { l -> addMessage(l.text, l.time, Person.Builder().setName(l.sender.ifEmpty { e.chatTitle }).build()) }
        }
        val open = PendingIntent.getActivity(app, id(e.chatId),
            Intent(app, MainActivity::class.java).putExtra(EXTRA_CHAT, e.chatId).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val channel = channelFor(app, SoundPlayer.forChat(app, e.chatId))
        val n = Notification.Builder(app, channel)
            .setSmallIcon(R.drawable.ic_notify)
            .setStyle(style)
            .setContentTitle(e.chatTitle)
            .setContentText(if (e.sender.isNotEmpty()) "${e.sender}: ${e.text}" else e.text)
            .setNumber(e.unread)
            .setWhen(e.date * 1000)
            .setShowWhen(true)
            .setCategory(Notification.CATEGORY_MESSAGE)
            .setVisibility(Notification.VISIBILITY_PRIVATE)
            .setPublicVersion(Notification.Builder(app, channel)
                .setSmallIcon(R.drawable.ic_notify)
                .setContentTitle(app.getString(R.string.app_name))
                .setContentText(app.getString(R.string.new_message)).build())
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        app.getSystemService(NotificationManager::class.java).notify(id(e.chatId), n)
        vibrate(app)
        wakeScreen(app)
    }

    /** Setting "Vibrazione per i nuovi messaggi" (on by default). */
    fun vibrateEnabled(context: Context): Boolean {
        val v by Prefs(context).bool("vibrate", true)
        return v
    }

    fun setVibrate(context: Context, on: Boolean) { var v by Prefs(context).bool("vibrate", true); v = on }

    private var lastVibration = -10_000L
    /** How many times PaperChat vibrated (for the tests). */
    var vibrations = 0
        private set

    /** Tests: forget the last vibration (the clock starts again in every test). */
    fun resetVibration() { lastVibration = -10_000L }

    /**
     * Two clear pulses, as a phone does for an SMS. Not with the phone on silent or in Do Not Disturb,
     * and at most once every few seconds when many messages arrive together.
     */
    fun vibrate(context: Context) {
        if (!vibrateEnabled(context)) return
        val now = android.os.SystemClock.elapsedRealtime()
        if (now - lastVibration < 3000) return
        val audio = context.getSystemService(android.media.AudioManager::class.java)
        if (audio.ringerMode == android.media.AudioManager.RINGER_MODE_SILENT) return
        val nm = context.getSystemService(NotificationManager::class.java)
        if (nm.currentInterruptionFilter > NotificationManager.INTERRUPTION_FILTER_ALL) return
        lastVibration = now
        vibrations++
        runCatching {
            val attrs = android.media.AudioAttributes.Builder()
                .setUsage(android.media.AudioAttributes.USAGE_NOTIFICATION_COMMUNICATION_INSTANT).build()
            context.getSystemService(android.os.Vibrator::class.java)
                .vibrate(android.os.VibrationEffect.createWaveform(PATTERN, -1), attrs)
        }
    }

    /** Off, on, off, on (ms): the same as the Kompakt's Messages app. */
    val PATTERN = longArrayOf(0, 350, 250, 350)

    /** Setting "Accendi lo schermo all'arrivo di un messaggio" (on by default). */
    fun wakeEnabled(context: Context): Boolean {
        val v by Prefs(context).bool("wake_screen", true)
        return v
    }

    fun setWake(context: Context, on: Boolean) { var v by Prefs(context).bool("wake_screen", true); v = on }

    /** Turns the screen on for a few seconds, so the lock screen shows the new message (as for an SMS). */
    @Suppress("DEPRECATION")
    fun wakeScreen(context: Context) {
        if (!wakeEnabled(context)) return
        val pm = context.getSystemService(android.os.PowerManager::class.java)
        if (pm.isInteractive) return
        runCatching {
            pm.newWakeLock(android.os.PowerManager.SCREEN_BRIGHT_WAKE_LOCK or android.os.PowerManager.ACQUIRE_CAUSES_WAKEUP or
                android.os.PowerManager.ON_AFTER_RELEASE, "PaperChat:newMessage").acquire(4000)
        }
    }

    /** The quiet, permanent notification Android requires while PaperChat stays connected. */
    fun connection(context: Context): Notification =
        Notification.Builder(context, CHANNEL_SERVICE)
            .setSmallIcon(R.drawable.ic_notify)
            .setContentTitle(context.getString(R.string.connection_title))
            .setContentText(context.getString(R.string.connection_text))
            .setOngoing(true)
            .setContentIntent(PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java),
                PendingIntent.FLAG_IMMUTABLE))
            .build()
}

/** How notifications arrive; chosen in Impostazioni. */
enum class NotifyMode {
    ALWAYS, PERIODIC, OFF;

    companion object {
        private const val JOB_ID = 42

        fun get(context: Context): NotifyMode {
            val v by Prefs(context).string("notify", ALWAYS.name)
            return entries.firstOrNull { it.name == v } ?: ALWAYS
        }

        fun set(context: Context, mode: NotifyMode) {
            var v by Prefs(context).string("notify", ALWAYS.name)
            v = mode.name
            apply(context)
        }

        /** Starts or stops the connection and the periodic check. Call it while the app is in front, or at boot. */
        fun apply(context: Context) {
            val ctx = context.applicationContext
            val session by Prefs(ctx).bool("session")
            if (!session) { stop(ctx); return }
            val jobs = ctx.getSystemService(JobScheduler::class.java)
            when (get(ctx)) {
                ALWAYS -> {
                    jobs.cancel(JOB_ID)
                    runCatching { ctx.startForegroundService(Intent(ctx, SyncService::class.java)) }
                }
                PERIODIC -> {
                    ctx.stopService(Intent(ctx, SyncService::class.java))
                    jobs.schedule(JobInfo.Builder(JOB_ID, ComponentName(ctx, PeriodicSyncJob::class.java))
                        .setPeriodic(15 * 60 * 1000L)
                        .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                        .setPersisted(true)
                        .build())
                }
                OFF -> stop(ctx)
            }
        }

        fun stop(context: Context) {
            val ctx = context.applicationContext
            ctx.stopService(Intent(ctx, SyncService::class.java))
            ctx.getSystemService(JobScheduler::class.java).cancel(JOB_ID)
        }
    }
}

/** "Sempre connessa": keeps TDLib (and its connection) alive, so messages arrive at once. */
class SyncService : Service() {
    override fun onCreate() {
        super.onCreate()
        Notifier.channels(this)
        val type = if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_REMOTE_MESSAGING
        else ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
        startForeground(1, Notifier.connection(this), type)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        Notifier.attach(this, Backend.get(this))
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null
}

/** "Ogni 15 minuti": wakes TDLib up, lets it fetch what arrived, then lets the phone sleep. */
class PeriodicSyncJob : JobService() {
    private val handler = Handler(Looper.getMainLooper())

    override fun onStartJob(params: JobParameters): Boolean {
        Notifier.attach(this, Backend.get(this))
        handler.postDelayed({ jobFinished(params, false) }, 25_000)
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean = false
}

/** After a restart of the phone. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED) NotifyMode.apply(context)
    }
}
