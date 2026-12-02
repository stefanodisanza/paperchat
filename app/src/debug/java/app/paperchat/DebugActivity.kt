package app.paperchat

import android.app.Activity
import android.os.Bundle
import app.paperchat.ui.SquareVideo
import java.io.File

/**
 * Debug builds only: tries the round-video crop on a real device and writes the outcome to
 * files/square-result.txt.
 *   adb shell am start -n app.paperchat/.DebugActivity --es in <file in app files> --es out <file>
 */
class DebugActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Debug: which notification channels does the Kompakt's lock screen list? (probe=sound|vibrate|silent)
        intent.getStringExtra("probe")?.let { kind ->
            val nm = getSystemService(android.app.NotificationManager::class.java)
            val ch = android.app.NotificationChannel("probe_$kind", "Probe $kind", android.app.NotificationManager.IMPORTANCE_HIGH).apply {
                when (kind) {
                    "sound" -> Unit
                    "vibrate" -> { setSound(null, null); enableVibration(true) }
                    else -> { setSound(null, null); enableVibration(false) }
                }
            }
            nm.createNotificationChannel(ch)
            nm.notify(100 + kind.length, android.app.Notification.Builder(this, ch.id).setSmallIcon(R.drawable.ic_notify)
                .setContentTitle("Prova $kind").setContentText("canale $kind").build())
            finish()
            return
        }
        // Debug: a sample notification, to check the lock screen and the launcher badge.
        intent.getStringExtra("notify")?.let { text ->
            app.paperchat.notify.Notifier.attach(this, Backend.get(this))
            app.paperchat.notify.Notifier.show(app.paperchat.data.Event.NewMessage(
                1000L + (System.currentTimeMillis() % 100000), 1L, "PaperChat (prova)", "", text, System.currentTimeMillis() / 1000, false, 1))
            finish()
            return
        }
        // Debug: saving to the Gallery (a small test picture), result in files/save-test.txt.
        if (intent.getBooleanExtra("savetest", false)) {
            val f = File(cacheDir, "save-test.jpg")
            f.outputStream().use { out ->
                android.graphics.Bitmap.createBitmap(64, 64, android.graphics.Bitmap.Config.ARGB_8888)
                    .apply { eraseColor(android.graphics.Color.GRAY) }.compress(android.graphics.Bitmap.CompressFormat.JPEG, 80, out)
            }
            val r = runCatching { app.paperchat.ui.Gallery.save(this, f.absolutePath, "PaperChat_test.jpg") }
            File(filesDir, "save-test.txt").writeText(r.fold({ "ok: $it" }, { "error: $it" }))
            finish()
            return
        }
        // Debug: does the call engine load on this phone? Writes its protocol versions.
        if (intent.getBooleanExtra("versions", false)) {
            val r = runCatching { org.thunderdog.challegram.voip.TgCallsController.versions().joinToString() }
            File(filesDir, "calls-versions.txt").writeText(r.fold({ "ok: $it" }, { "error: $it" }))
            finish()
            return
        }
        val input = File(filesDir, intent.getStringExtra("in") ?: return finish())
        val output = File(filesDir, intent.getStringExtra("out") ?: return finish())
        val report = File(filesDir, "square-result.txt").apply { writeText("started\n") }
        Thread {
            val start = System.currentTimeMillis()
            val ok = SquareVideo.crop(input, output)
            report.appendText("ok=$ok ms=${System.currentTimeMillis() - start} size=${output.length()}\n${SquareVideo.lastError}\n")
            runOnUiThread { finish() }
        }.start()
    }
}
