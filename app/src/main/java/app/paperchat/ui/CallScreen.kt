package app.paperchat.ui

import android.graphics.Color
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import app.paperchat.MainActivity
import app.paperchat.R
import app.paperchat.call.CallManager
import app.paperchat.data.CallPhase
import app.paperkit.Ink
import app.paperkit.Screen

/**
 * A Telegram call on E Ink: the name, what is happening, the 4 emoji of the encryption key (the same on both
 * phones, as in Telegram), and big buttons. The timer changes once a second, the only moving thing.
 */
class CallScreen(act: MainActivity) : Screen(act) {
    private lateinit var name: TextView
    private lateinit var status: TextView
    private lateinit var emojis: TextView
    private lateinit var buttons: LinearLayout
    private var shownPhase: CallPhase? = null
    private val tick = object : Runnable {
        override fun run() { updateStatus(); status.postDelayed(this, 1000) }
    }

    override fun build(): View {
        val root = Ink.column(act)
        Kit.bar(act, root, str(R.string.call_title))
        val body = Ink.column(act).apply { gravity = Gravity.CENTER_HORIZONTAL; setPadding(dp(16), dp(28), dp(16), dp(12)) }
        root.addView(body, Ink.fill())
        name = Kit.text(act, "", Ink.DISPLAY, bold = true, lines = 2).apply { gravity = Gravity.CENTER }
        status = Kit.text(act, "", Kit.BODY).apply { gravity = Gravity.CENTER }
        emojis = Kit.text(act, "", 30f).apply { gravity = Gravity.CENTER; letterSpacing = 0.2f }
        body.addView(name, Ink.full())
        body.addView(status, Ink.full(act, 10))
        body.addView(emojis, Ink.full(act, 24))
        body.addView(View(act), Ink.fill())
        buttons = Ink.column(act)
        body.addView(buttons, Ink.full())
        return root
    }

    override fun onShow() {
        // Only the call screen shows over the lock screen (to answer without unlocking), as in Telegram.
        act.setShowWhenLocked(true)
        act.setTurnScreenOn(true)
        CallManager.onChange = { refresh() }
        refresh()
        status.postDelayed(tick, 1000)
    }

    override fun onHide() {
        act.setShowWhenLocked(false)
        act.setTurnScreenOn(false)
        CallManager.onChange = { (act as MainActivity).callChanged() }
        status.removeCallbacks(tick)
    }

    override fun onBack(): Boolean = CallManager.active // during a call, Back does not hang up

    private fun refresh() {
        val c = CallManager.call
        if (c == null) { act.back(); return }
        name.text = c.name
        emojis.text = c.emojis.joinToString(" ")
        emojis.visibility = if (c.emojis.isEmpty()) View.INVISIBLE else View.VISIBLE
        updateStatus()
        if (shownPhase != c.phase || c.phase == CallPhase.READY) {
            shownPhase = c.phase
            buttons.removeAllViews()
            when (c.phase) {
                CallPhase.INCOMING -> row(
                    Ink.button(act, str(R.string.call_decline), Kit.BODY) { CallManager.hangUp() },
                    Ink.button(act, str(R.string.call_answer), Kit.BODY) {
                        (act as MainActivity).withPermissions(android.Manifest.permission.RECORD_AUDIO) { ok ->
                            if (ok) CallManager.accept() else CallManager.hangUp()
                        }
                    }.apply { isSelected = true })
                CallPhase.ENDED, CallPhase.FAILED -> Unit
                else -> {
                    row(Ink.button(act, str(if (CallManager.muted) R.string.call_unmute else R.string.call_mute), Kit.BODY) { CallManager.toggleMute() }
                            .apply { isSelected = CallManager.muted },
                        Ink.button(act, str(R.string.call_speaker), Kit.BODY) { CallManager.toggleSpeaker() }
                            .apply { isSelected = CallManager.speaker })
                    buttons.addView(Ink.button(act, str(R.string.call_hangup), Kit.BODY) { CallManager.hangUp() }.apply {
                        background = Ink.box(act, Color.BLACK, 2, 6); setTextColor(Color.WHITE)
                    }, Ink.full(act, 10))
                }
            }
        }
    }

    private fun row(a: View, b: View) {
        val r = Ink.row(act)
        r.addView(a, Ink.cell(act, 4)); r.addView(b, Ink.cell(act, 4))
        buttons.addView(r, Ink.full())
    }

    private fun updateStatus() {
        val c = CallManager.call ?: return
        status.text = when (c.phase) {
            CallPhase.INCOMING -> str(R.string.call_incoming)
            CallPhase.REQUESTING -> str(R.string.call_requesting)
            CallPhase.RINGING -> str(R.string.call_ringing)
            CallPhase.CONNECTING, CallPhase.READY ->
                if (CallManager.connectedAt > 0) duration((SystemClock.elapsedRealtime() - CallManager.connectedAt) / 1000)
                else str(R.string.call_connecting)
            CallPhase.HANGING_UP -> str(R.string.call_ending)
            CallPhase.ENDED -> str(when (c.reason) {
                "declined" -> R.string.call_declined
                "missed" -> R.string.call_missed
                else -> R.string.call_ended
            })
            CallPhase.FAILED -> str(R.string.call_failed) + if (c.reason.isNotEmpty()) "\n" + c.reason else ""
        }
    }

    private fun duration(s: Long) = String.format(java.util.Locale.ROOT, "%d:%02d", s / 60, s % 60)
}
