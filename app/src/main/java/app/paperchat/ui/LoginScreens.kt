package app.paperchat.ui

import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import app.paperchat.BuildConfig
import app.paperchat.MainActivity
import app.paperchat.R
import app.paperchat.data.Auth
import app.paperchat.data.CodeVia
import app.paperchat.notify.NotifyMode
import app.paperkit.Ink
import app.paperkit.Screen

private val Screen.tg get() = (act as MainActivity).tg

/** "Connessione a Telegram…" while TDLib starts or logs out. */
class StartingScreen(act: MainActivity) : Screen(act) {
    override fun build(): View = Ink.column(act).apply {
        Kit.bar(act, this, act.getString(R.string.app_name))
        addView(Kit.text(act, str(R.string.connecting), lines = 3).apply { setPadding(dp(14), dp(18), dp(14), 0) }, Ink.full())
    }
}

/**
 * One login step per screen: phone number, code, 2FA password, email (when Telegram asks for it).
 * The next step arrives from Telegram as a new [Auth] state; MainActivity then shows a new LoginScreen.
 */
class LoginScreen(act: MainActivity, val auth: Auth) : Screen(act) {

    private lateinit var field: EditText
    private lateinit var next: TextView
    private lateinit var errorText: TextView

    override fun build(): View {
        val root = Ink.column(act)
        Kit.bar(act, root, str(R.string.login_title))
        val body = Ink.column(act).apply { setPadding(dp(14), dp(14), dp(14), dp(10)) }
        root.addView(body, Ink.fill())

        if (BuildConfig.TELEGRAM_API_ID == 0 && auth == Auth.WaitPhone) {
            body.addView(Kit.text(act, str(R.string.login_no_keys), lines = 6), Ink.full())
        }

        val (info, hint, type) = when (auth) {
            Auth.WaitPhone -> Triple(str(R.string.login_phone_info), str(R.string.login_phone_hint), InputType.TYPE_CLASS_PHONE)
            is Auth.WaitCode -> Triple(codeInfo(auth), str(R.string.login_code_hint), InputType.TYPE_CLASS_NUMBER)
            is Auth.WaitPassword -> Triple(
                str(R.string.login_password_info) + if (auth.hint.isNotBlank()) "\n" + str(R.string.login_password_reminder, auth.hint) else "",
                str(R.string.login_password_hint),
                InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD)
            Auth.WaitEmail -> Triple(str(R.string.login_email_info), str(R.string.login_email_hint),
                InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS)
            is Auth.WaitEmailCode -> Triple(str(R.string.login_email_code_info, auth.pattern), str(R.string.login_code_hint), InputType.TYPE_CLASS_NUMBER)
            is Auth.Unsupported -> Triple(str(R.string.login_unsupported, auth.what), "", 0)
            else -> Triple("", "", 0)
        }
        body.addView(Kit.text(act, info, lines = 8), Ink.full())

        if (type != 0) {
            field = Ink.field(act, hint, EditorInfo.IME_ACTION_GO) { submit() }.apply {
                inputType = type
                textSize = Kit.BODY
                if (auth == Auth.WaitPhone) setText("+39 ")
            }
            body.addView(field, Ink.full(act, 16))
            next = Ink.button(act, str(R.string.login_next), Kit.BODY) { submit() }
            body.addView(next, Ink.full(act, 12))
        }
        errorText = Kit.text(act, "", lines = 4).bold()
        body.addView(errorText, Ink.full(act, 12))

        if (auth is Auth.WaitCode || auth is Auth.WaitPassword || auth is Auth.Unsupported) {
            body.addView(View(act), Ink.fill())
            body.addView(Ink.button(act, str(R.string.login_change_number)) { tg.logOut() }, Ink.full())
        } else {
            body.addView(View(act), Ink.fill())
        }
        body.addView(Kit.small(act, str(R.string.notice)).apply { maxLines = 3; gravity = Gravity.CENTER },
            Ink.full(act, 12))
        return root
    }

    private fun codeInfo(a: Auth.WaitCode) = when (a.via) {
        CodeVia.APP -> str(R.string.login_code_app)
        CodeVia.SMS -> str(R.string.login_code_sms, a.phone)
        CodeVia.CALL -> str(R.string.login_code_call, a.phone)
        CodeVia.EMAIL -> str(R.string.login_code_email)
        CodeVia.OTHER -> str(R.string.login_code_other)
    }

    private fun submit() {
        val value = field.text.toString().trim()
        if (value.isEmpty() || !next.isEnabled) return
        next.isEnabled = false
        next.text = str(R.string.login_wait)
        errorText.text = ""
        act.hideKeyboard()
        act.async(this, {
            when (auth) {
                Auth.WaitPhone -> tg.sendPhone(value.replace(" ", ""))
                is Auth.WaitCode -> tg.sendCode(value)
                is Auth.WaitPassword -> tg.sendPassword(value)
                Auth.WaitEmail -> tg.sendEmail(value)
                is Auth.WaitEmailCode -> tg.sendEmailCode(value)
                else -> Unit
            }
        }) { r -> r.onFailure { error(it.message ?: str(app.paperkit.R.string.paper_error)) } }
    }

    /** Telegram refused the value: show why and let the user try again. */
    fun error(message: String) {
        errorText.text = message
        if (::next.isInitialized) {
            next.isEnabled = true
            next.text = str(R.string.login_next)
        }
    }
}

/** Opened from "•••" in the chat list: notifications, about, log out. */
class SettingsScreen(act: MainActivity) : Screen(act) {
    private var confirming = false
    private lateinit var info: TextView

    override fun build(): View {
        val root = Ink.column(act)
        Kit.backBar(act, root, str(R.string.settings)) { act.back() }
        val body = Ink.column(act).apply { setPadding(dp(14), dp(6), dp(14), dp(6)) }
        root.addView(body, Ink.fill())

        // Notifications: always connected, every 15 minutes, or off.
        body.addView(Kit.text(act, str(R.string.notify_title), bold = true), Ink.full())
        val modes = NotifyMode.entries
        info = Kit.small(act, "").apply { maxLines = 4 }
        body.addView(Ink.choice(act, listOf(str(R.string.notify_always), str(R.string.notify_periodic), str(R.string.notify_off)),
            modes.indexOf(NotifyMode.get(act)), Kit.SMALL) { i ->
            NotifyMode.set(act, modes[i])
            showInfo()
        }, Ink.full(act, 6))
        body.addView(info, Ink.full(act, 4))
        showInfo()
        val pm = act.getSystemService(android.os.PowerManager::class.java)
        if (!pm.isIgnoringBatteryOptimizations(act.packageName)) {
            body.addView(Ink.button(act, str(R.string.battery_button), Kit.SMALL) {
                runCatching {
                    act.startActivity(android.content.Intent(android.provider.Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                        android.net.Uri.parse("package:" + act.packageName)))
                }.onFailure { act.notice(str(R.string.no_app)) }
            }, Ink.full(act, 8))
        }

        // When a message arrives: wake the screen (so the lock screen shows it) and vibrate. Two on/off buttons
        // on one row, to keep the whole page on the screen (no scrolling on E Ink).
        body.addView(Kit.small(act, str(R.string.on_new_message)), Ink.full(act, 2))
        val arrive = Ink.row(act)
        fun toggle(label: Int, on: Boolean, set: (Boolean) -> Unit) = Ink.button(act, str(label), Kit.SMALL) {}.apply {
            isSelected = on
            setOnClickListener { isSelected = !isSelected; set(isSelected) }
        }
        arrive.addView(toggle(R.string.wake_short, app.paperchat.notify.Notifier.wakeEnabled(act)) {
            app.paperchat.notify.Notifier.setWake(act, it)
        }, Ink.cell(act, 3, weight = 1.6f))
        arrive.addView(toggle(R.string.vibrate_short, app.paperchat.notify.Notifier.vibrateEnabled(act)) {
            app.paperchat.notify.Notifier.setVibrate(act, it)
            if (it) app.paperchat.notify.Notifier.vibrate(act)
        }, Ink.cell(act, 3))
        body.addView(arrive, Ink.full(act, 2))
        // Language: the phone's, or Italian / English for this app only.
        val lang = Ink.row(act)
        lang.addView(Kit.small(act, str(R.string.language)), LinearLayout.LayoutParams(dp(56), -2))
        val langs = app.paperchat.Lang.choices
        lang.addView(Ink.choice(act, listOf(str(R.string.lang_auto), "Italiano", "English"),
            langs.indexOf(app.paperchat.Lang.get(act)).coerceAtLeast(0), Kit.SMALL) { i ->
            if (langs[i] != app.paperchat.Lang.get(act)) { app.paperchat.Lang.set(act, langs[i]); act.recreate() }
        }, LinearLayout.LayoutParams(0, -2, 1f))
        body.addView(lang, Ink.full(act, 2))
        val extra = Ink.row(act)
        extra.addView(Ink.button(act, str(R.string.sounds), Kit.SMALL) { act.push(SoundPickerScreen(act as MainActivity, 0)) }, Ink.cell(act, 3))
        // The guide also says what PaperChat is (unofficial client, Telegram API): no need to repeat it here.
        extra.addView(Ink.button(act, str(R.string.guide), Kit.SMALL) {
            act.push(OnboardingScreen(act as MainActivity) { act.back() })
        }, Ink.cell(act, 3))
        body.addView(extra, Ink.full(act, 2))
        body.addView(Kit.small(act, str(R.string.version, BuildConfig.VERSION_NAME)), Ink.full(act, 2))
        body.addView(View(act), Ink.fill())
        lateinit var out: TextView
        out = Ink.button(act, str(R.string.logout), Kit.BODY) {
            if (!confirming) {
                confirming = true
                out.text = str(R.string.logout_confirm)
                out.isSelected = true
            } else {
                out.isEnabled = false
                act.async(this, { tg.logOut() }) {}
            }
        }
        body.addView(out, LinearLayout.LayoutParams(-1, -2))
        return root
    }

    private fun showInfo() {
        info.text = str(when (NotifyMode.get(act)) {
            NotifyMode.ALWAYS -> R.string.notify_always_info
            NotifyMode.PERIODIC -> R.string.notify_periodic_info
            NotifyMode.OFF -> R.string.notify_off_info
        })
    }
}
