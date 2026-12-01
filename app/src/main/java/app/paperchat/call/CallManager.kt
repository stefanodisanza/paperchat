package app.paperchat.call

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.Ringtone
import android.media.RingtoneManager
import android.media.ToneGenerator
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.util.Log
import app.paperchat.MainActivity
import app.paperchat.R
import app.paperchat.data.CallInfo
import app.paperchat.data.CallPhase
import app.paperchat.data.Event
import app.paperchat.data.Telegram
import org.drinkless.tdlib.TdApi
import org.thunderdog.challegram.voip.CallConfiguration
import org.thunderdog.challegram.voip.CallOptions
import org.thunderdog.challegram.voip.TgCallsController
import java.io.File

/**
 * Telegram calls, as in Telegram X: TDLib does the signaling (create, accept, keys, servers),
 * the tgcalls engine (WebRTC) carries the audio, end-to-end encrypted with the key TDLib negotiated.
 */
object CallManager {
    private const val TAG = "PaperChatCalls"
    const val EXTRA_CALL = "call"
    private const val CHANNEL = "calls"
    private const val NOTIFICATION = 7

    private lateinit var app: Context
    private var tg: Telegram? = null
    private val main = Handler(Looper.getMainLooper())

    /** The call in progress (or just ended), null when none. */
    var call: CallInfo? = null
        private set
    /** When the audio connected (elapsedRealtime), 0 before. */
    var connectedAt = 0L
        private set
    var muted = false
        private set
    var speaker = false
        private set
    var signalBars = 0
        private set

    /** The call screen listens here (main thread). */
    var onChange: (() -> Unit)? = null

    private var engine: TgCallsController? = null
    private var ringtone: Ringtone? = null
    private var ringback: ToneGenerator? = null

    fun attach(context: Context, telegram: Telegram) {
        if (tg === telegram) return
        app = context.applicationContext
        tg = telegram
        telegram.listeners.add { e -> main.post { onEvent(e) } }
    }

    private fun onEvent(e: Event) {
        when (e) {
            is Event.CallChanged -> changed(e.call)
            is Event.CallSignaling -> if (e.callId == call?.id) engine?.receiveSignalingData(e.data)
            else -> Unit
        }
    }

    private fun changed(c: CallInfo) {
        val previous = call
        if (previous != null && previous.id != c.id && previous.phase !in listOf(CallPhase.ENDED, CallPhase.FAILED)) {
            // Busy with another call: decline the new one, as Telegram does.
            if (c.phase == CallPhase.INCOMING) Thread { runCatching { tg?.hangUp(c.id, 0, 0) } }.start()
            return
        }
        call = c
        when (c.phase) {
            CallPhase.INCOMING -> { ring(); showIncoming(c) }
            CallPhase.REQUESTING, CallPhase.RINGING -> { if (c.outgoing) ringback() }
            CallPhase.READY -> { stopRinging(); startEngine(c) }
            CallPhase.CONNECTING -> stopRinging()
            CallPhase.ENDED, CallPhase.FAILED -> finish()
            CallPhase.HANGING_UP -> Unit
        }
        onChange?.invoke()
    }

    // ---- Actions (from the call screen) ----

    fun start(userId: Long, done: (Throwable?) -> Unit) {
        Thread {
            val r = runCatching { tg!!.startCall(userId) }
            main.post { done(r.exceptionOrNull()) }
        }.start()
        CallService.start(app)
    }

    fun accept() {
        val c = call ?: return
        stopRinging()
        CallService.start(app)
        Thread { runCatching { tg!!.acceptCall(c.id) }.onFailure { Log.w(TAG, "accept", it) } }.start()
    }

    fun hangUp() {
        val c = call ?: return
        val seconds = if (connectedAt > 0) ((SystemClock.elapsedRealtime() - connectedAt) / 1000).toInt() else 0
        val connection = runCatching { engine?.connectionId ?: 0 }.getOrDefault(0)
        stopRinging()
        Thread { runCatching { tg!!.hangUp(c.id, seconds, connection) }.onFailure { Log.w(TAG, "hangup", it) } }.start()
    }

    fun toggleMute() {
        muted = !muted
        engine?.setMicrophoneMuted(muted)
        onChange?.invoke()
    }

    fun toggleSpeaker() {
        speaker = !speaker
        @Suppress("DEPRECATION")
        app.getSystemService(AudioManager::class.java).isSpeakerphoneOn = speaker
        onChange?.invoke()
    }

    val active get() = call?.phase?.let { it != CallPhase.ENDED && it != CallPhase.FAILED } == true

    // ---- Engine ----

    private fun startEngine(c: CallInfo) {
        if (engine != null) return
        val ready = c.ready as? TdApi.CallStateReady ?: return
        val mine = runCatching { TgCallsController.versions().toSet() }.getOrDefault(emptySet())
        val version = ready.protocol.libraryVersions.firstOrNull { it in mine && it != "11.0.0" }
        if (version == null) {
            Log.w(TAG, "no common tgcalls version: ${ready.protocol.libraryVersions.toList()} vs $mine")
            hangUp()
            return
        }
        // WebRTC's Java side needs the app context (audio device, buffer sizes), as Telegram X sets at startup.
        org.webrtc.ContextUtils.initialize(app)
        val dir = File(app.filesDir, "calls").apply { mkdirs() }
        val config = CallConfiguration(ready, c.outgoing, File(dir, "persistent.json").absolutePath,
            File(app.cacheDir, "call.log").absolutePath, 10_000, 30_000)
        val options = CallOptions(networkType(), true, 1, muted)
        val am = app.getSystemService(AudioManager::class.java)
        am.mode = AudioManager.MODE_IN_COMMUNICATION
        @Suppress("DEPRECATION")
        am.isSpeakerphoneOn = speaker
        engine = runCatching {
            TgCallsController(version, config, options, object : TgCallsController.Listener {
                override fun onStateChanged(state: Int) = main.post {
                    if (state == TgCallsController.STATE_ESTABLISHED && connectedAt == 0L) connectedAt = SystemClock.elapsedRealtime()
                    if (state == TgCallsController.STATE_FAILED) hangUp()
                    onChange?.invoke()
                }.let { }
                override fun onSignalBars(bars: Int) = main.post { signalBars = bars; onChange?.invoke() }.let { }
                override fun onSignalingData(data: ByteArray) { tg?.sendCallSignaling(c.id, data) }
                override fun onStopped() {}
            })
        }.onFailure { Log.e(TAG, "engine", it) }.getOrNull()
        if (engine == null) hangUp()
    }

    private fun networkType(): Int {
        val cm = app.getSystemService(ConnectivityManager::class.java)
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return TgCallsController.NETWORK_UNKNOWN
        return when {
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> TgCallsController.NETWORK_WIFI
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> TgCallsController.NETWORK_ETHERNET
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> TgCallsController.NETWORK_LTE
            else -> TgCallsController.NETWORK_UNKNOWN
        }
    }

    private fun finish() {
        stopRinging()
        engine?.destroy()
        engine = null
        val am = app.getSystemService(AudioManager::class.java)
        am.mode = AudioManager.MODE_NORMAL
        @Suppress("DEPRECATION")
        am.isSpeakerphoneOn = false
        app.getSystemService(NotificationManager::class.java).cancel(NOTIFICATION)
        CallService.stop(app)
        val ended = call
        // The screen shows "Chiamata terminata" for a moment, then the call is forgotten.
        main.postDelayed({
            if (call === ended) { call = null; connectedAt = 0; muted = false; speaker = false; onChange?.invoke() }
        }, 2500)
    }

    // ---- Ringing ----

    private fun ring() {
        val am = app.getSystemService(AudioManager::class.java)
        if (am.ringerMode == AudioManager.RINGER_MODE_NORMAL) runCatching {
            ringtone = RingtoneManager.getRingtone(app, RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE))?.apply {
                audioAttributes = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE).build()
                isLooping = true
                play()
            }
        }
        if (am.ringerMode != AudioManager.RINGER_MODE_SILENT) runCatching {
            app.getSystemService(Vibrator::class.java).vibrate(VibrationEffect.createWaveform(longArrayOf(0, 600, 900), 0))
        }
    }

    private fun ringback() {
        if (ringback != null) return
        ringback = runCatching { ToneGenerator(AudioManager.STREAM_VOICE_CALL, 70).apply { startTone(ToneGenerator.TONE_SUP_RINGTONE) } }.getOrNull()
    }

    private fun stopRinging() {
        ringtone?.stop(); ringtone = null
        ringback?.stopTone(); ringback?.release(); ringback = null
        runCatching { app.getSystemService(Vibrator::class.java).cancel() }
    }

    // ---- Notifications ----

    fun channel(context: Context) {
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, context.getString(R.string.channel_calls), NotificationManager.IMPORTANCE_HIGH).apply {
                setSound(null, null) // PaperChat rings itself, with the phone's ringtone
                enableVibration(false)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            })
    }

    private fun openApp(context: Context) = PendingIntent.getActivity(context, 70,
        Intent(context, MainActivity::class.java).putExtra(EXTRA_CALL, true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    /** Incoming call: full-screen on the lock screen, as Telegram. */
    private fun showIncoming(c: CallInfo) {
        channel(app)
        val n = Notification.Builder(app, CHANNEL)
            .setSmallIcon(R.drawable.ic_notify)
            .setContentTitle(c.name)
            .setContentText(app.getString(R.string.call_incoming))
            .setCategory(Notification.CATEGORY_CALL)
            .setOngoing(true)
            .setFullScreenIntent(openApp(app), true)
            .setContentIntent(openApp(app))
            .build()
        app.getSystemService(NotificationManager::class.java).notify(NOTIFICATION, n)
    }

    fun ongoing(context: Context): Notification = Notification.Builder(context, CHANNEL)
        .setSmallIcon(R.drawable.ic_notify)
        .setContentTitle(call?.name ?: context.getString(R.string.app_name))
        .setContentText(context.getString(R.string.call_ongoing))
        .setCategory(Notification.CATEGORY_CALL)
        .setOngoing(true)
        .setContentIntent(openApp(context))
        .build()
}

/** Keeps the microphone and the app alive during a call (foreground service of type microphone). */
class CallService : Service() {
    override fun onCreate() {
        super.onCreate()
        CallManager.channel(this)
        startForeground(8, CallManager.ongoing(this), ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int) = START_NOT_STICKY
    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        fun start(context: Context) { runCatching { context.startForegroundService(Intent(context, CallService::class.java)) } }
        fun stop(context: Context) { context.stopService(Intent(context, CallService::class.java)) }
    }
}

@Suppress("unused") private val sdk = Build.VERSION.SDK_INT
