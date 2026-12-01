package app.paperchat

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import app.paperchat.ui.Dates
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.util.TimeZone

/**
 * Screenshots for the Mudita store, in English, with made-up chats (no real people), at the Kompakt's
 * 480×800, saved in build/store.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "en-rUS-w320dp-h533dp-port-hdpi")
class StoreScreenshotsTest {
    private lateinit var fake: FakeTelegram
    private lateinit var act: MainActivity

    private fun start(onboarded: Boolean = true) {
        TimeZone.setDefault(TimeZone.getTimeZone("Europe/London"))
        Dates.now = { FakeTelegram.NOW * 1000 }
        Backend.reset()
        RuntimeEnvironment.getApplication().getSharedPreferences("settings", 0).edit().putBoolean("onboarded", onboarded).commit()
        fake = FakeTelegram(english = true)
        Backend.factory = { fake }
        act = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        idle()
    }

    @Before fun setUp() = Unit
    @After fun tearDown() = Backend.reset()

    private fun idle(times: Int = 6) = repeat(times) { Thread.sleep(60); shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(400)) }
    private val root get() = act.window.decorView

    private fun shoot(name: String) {
        val bmp = Bitmap.createBitmap(480, 800, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(android.graphics.Color.WHITE)
        root.draw(c)
        File("build/store").mkdirs()
        File("build/store/$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun all(v: View, pick: (View) -> Boolean): List<View> =
        (if (pick(v)) listOf(v) else emptyList()) + if (v is ViewGroup) (0 until v.childCount).flatMap { all(v.getChildAt(it), pick) } else emptyList()

    private fun click(text: String) {
        all(root) { it.isShown && it.isClickable && ((it is TextView && it.text.toString() == text) || it.contentDescription?.toString() == text) }
            .first().performClick()
        idle()
    }

    @Test
    fun storeScreenshots() {
        start(onboarded = false)
        shoot("01_welcome")
        click("Next page"); click("Next page"); click("Next page"); click("Next page")
        click("Start")
        shoot("02_chats")
        click("Giulia Bianchi")
        shoot("03_chat")
        all(root) { it is TextView && it.text.toString() == "So we meet at eight outside the cinema?" }.first().performLongClick(); idle()
        shoot("04_message_menu_reactions")
        click("Close")
        click("Emoji and stickers")
        click("Stickers")
        shoot("05_stickers")
        click("Keyboard")
        click("Info")
        shoot("06_contact_profile")
        click("Media"); repeat(3) { idle() }
        shoot("07_shared_media")
        act.back(); idle(); act.back(); idle(); act.back(); idle()
        click("Thursday football")
        shoot("08_group_poll")
        act.back(); idle()
        shadowOf(act.application).grantPermissions(android.Manifest.permission.RECORD_AUDIO)
        click("Giulia Bianchi")
        click("Call")
        shoot("09_call")
        click("Hang up"); idle(10)
        act.back(); idle()
        click("Profile")
        shoot("10_my_profile")
    }
}
