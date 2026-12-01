package app.paperchat

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import java.io.File
import app.paperchat.data.Auth
import app.paperchat.data.Event
import app.paperchat.data.TdTelegram
import app.paperchat.data.Telegram
import app.paperchat.ui.ChatListScreen
import app.paperchat.ui.LoginScreen
import app.paperchat.ui.StartingScreen
import app.paperkit.PaperActivity
import app.paperkit.Screen

/** One Telegram connection per process, shared by the activity across restarts. */
object Backend {
    /** Tests replace this with a fake before starting the activity. */
    var factory: (Context) -> Telegram = { TdTelegram(it.applicationContext) }
    private var instance: Telegram? = null

    fun get(context: Context): Telegram = instance ?: factory(context).also {
        instance = it
        app.paperchat.notify.Notifier.attach(context, it)
        app.paperchat.call.CallManager.attach(context, it)
        it.start()
    }

    fun reset() {
        instance = null
        app.paperchat.notify.Notifier.visibleChat = 0
    }
}

/** Screens that follow Telegram's updates while visible. */
interface Live {
    fun onEvent(e: Event)
}

class MainActivity : PaperActivity() {

    lateinit var tg: Telegram
        private set

    /** First start: the guide, then the normal flow. */
    override fun firstScreen(): Screen =
        if (app.paperchat.ui.OnboardingScreen.needed(this)) app.paperchat.ui.OnboardingScreen(this) { route(tg.auth, force = true) }
        else StartingScreen(this)

    override fun attachBaseContext(newBase: Context) = super.attachBaseContext(Lang.wrap(newBase))

    override fun onCreate(savedInstanceState: Bundle?) {
        Lang.applyToApp(applicationContext)
        tg = Backend.get(this)
        takeChat(intent)
        super.onCreate(savedInstanceState)
        tg.listeners.add(events)
        route(tg.auth)
        app.paperchat.call.CallManager.onChange = { callChanged() }
        if (intent?.getBooleanExtra(app.paperchat.call.CallManager.EXTRA_CALL, false) == true) callChanged()
    }

    /** A call started or rings: show the call screen (once). */
    fun callChanged() {
        if (app.paperchat.call.CallManager.active && current !is app.paperchat.ui.CallScreen) push(app.paperchat.ui.CallScreen(this))
    }

    /** Starts a Telegram call to [userId] (asks for the microphone first). */
    fun startCall(userId: Long) {
        withPermissions(android.Manifest.permission.RECORD_AUDIO) { ok ->
            if (!ok) return@withPermissions
            app.paperchat.call.CallManager.start(userId) { e -> if (e != null) notice(e.message ?: getString(R.string.call_failed)) }
        }
    }

    private val events: (Event) -> Unit = { e -> main.post { if (!isDestroyed) onEvent(e) } }

    override fun onDestroy() {
        tg.listeners.remove(events)
        super.onDestroy()
    }

    // ---- Opening a chat from a notification ----

    private var pendingChat = 0L

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        takeChat(intent)
        if (intent.getBooleanExtra(app.paperchat.call.CallManager.EXTRA_CALL, false)) callChanged()
        if (tg.auth == Auth.Ready) openPendingChat()
    }

    private fun takeChat(intent: Intent?) {
        val id = intent?.getLongExtra(app.paperchat.notify.Notifier.EXTRA_CHAT, 0L) ?: 0L
        if (id != 0L) { pendingChat = id; intent?.removeExtra(app.paperchat.notify.Notifier.EXTRA_CHAT) }
    }

    private fun openPendingChat() {
        val id = pendingChat
        if (id == 0L) return
        pendingChat = 0
        val home = current as? ChatListScreen ?: return
        async(home, { tg.chat(id) }) { r -> r.getOrNull()?.let {
            home()
            app.paperchat.ui.openChat(this, it)
        } }
    }

    // ---- Other apps (gallery, camera, files, contacts) and permissions ----

    private var resultCallback: ((Intent?) -> Unit)? = null
    private var permissionCallback: ((Boolean) -> Unit)? = null

    /** Opens another app and calls [done] with its answer (only when the user did not cancel). */
    fun launch(intent: Intent, done: (Intent?) -> Unit) {
        resultCallback = done
        try {
            @Suppress("DEPRECATION")
            startActivityForResult(intent, REQUEST_RESULT)
        } catch (e: ActivityNotFoundException) {
            resultCallback = null
            notice(getString(R.string.no_app))
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        @Suppress("DEPRECATION")
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQUEST_RESULT) return
        val cb = resultCallback
        resultCallback = null
        if (resultCode == RESULT_OK) cb?.invoke(data)
    }

    fun withPermissions(vararg permissions: String, done: (Boolean) -> Unit) {
        val missing = permissions.filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
        if (missing.isEmpty()) { done(true); return }
        permissionCallback = done
        requestPermissions(missing.toTypedArray(), REQUEST_PERMISSION)
    }

    fun hasPermission(p: String) = checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode != REQUEST_PERMISSION) return
        val cb = permissionCallback
        permissionCallback = null
        val ok = grantResults.isNotEmpty() && grantResults.all { it == PackageManager.PERMISSION_GRANTED }
        if (!ok) notice(getString(R.string.permission_denied))
        cb?.invoke(ok)
    }

    /** Copies what another app shared (content://…) into the cache, where TDLib can read it. Blocking. */
    fun copyToCache(uri: Uri): File {
        val name = contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }?.replace('/', '_') ?: "file-${System.currentTimeMillis()}"
        val dir = File(cacheDir, "out-${System.currentTimeMillis()}").apply { mkdirs() }
        val out = File(dir, name)
        contentResolver.openInputStream(uri)!!.use { input -> out.outputStream().use { input.copyTo(it) } }
        return out
    }

    private fun onEvent(e: Event) {
        when (e) {
            is Event.AuthChanged -> route(e.auth)
            is Event.Error -> (current as? LoginScreen)?.error(e.message) ?: notice(e.message)
            else -> (current as? Live)?.onEvent(e)
        }
    }

    /** Shows the screen that matches the login state (only when it changes). */
    private fun route(auth: Auth, force: Boolean = false) {
        // The first-start guide stays until "Inizia".
        if (current is app.paperchat.ui.OnboardingScreen && !force) return
        if (force && current is app.paperchat.ui.OnboardingScreen) reset(StartingScreen(this))
        val cur = current
        when (auth) {
            Auth.Starting, Auth.LoggingOut -> if (cur !is StartingScreen) reset(StartingScreen(this))
            Auth.Ready -> {
                if (cur is StartingScreen || cur is LoginScreen) reset(ChatListScreen(this))
                signedIn(true)
                openPendingChat()
            }
            else -> {
                if (!(cur is LoginScreen && cur.auth == auth)) reset(LoginScreen(this, auth))
                if (auth == Auth.WaitPhone) signedIn(false)
            }
        }
    }

    /** Notifications only make sense with an account: start or stop them with the session. */
    private fun signedIn(yes: Boolean) {
        var session by app.paperkit.Prefs(this).bool("session")
        session = yes
        if (yes) {
            if (android.os.Build.VERSION.SDK_INT >= 33) withPermissions(android.Manifest.permission.POST_NOTIFICATIONS) {}
            app.paperchat.notify.NotifyMode.apply(this)
        } else app.paperchat.notify.NotifyMode.stop(this)
    }

    companion object {
        private const val REQUEST_RESULT = 7
        private const val REQUEST_PERMISSION = 8
        const val FILES_AUTHORITY = "app.paperchat.files"
    }
}
