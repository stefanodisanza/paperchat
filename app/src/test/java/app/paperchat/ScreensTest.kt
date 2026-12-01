package app.paperchat

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.TextView
import app.paperchat.data.Auth
import app.paperchat.ui.ChatListScreen
import app.paperchat.ui.ChatScreen
import app.paperchat.ui.Dates
import app.paperchat.ui.LoginScreen
import app.paperchat.ui.SettingsScreen
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.util.TimeZone

/**
 * PaperChat on a simulated Mudita Kompakt (480x800 px, hdpi) with made-up chats.
 * Screenshots go to app/build/screens/.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "it-w320dp-h533dp-port-hdpi")
class ScreensTest {

    private lateinit var fake: FakeTelegram

    @Before
    fun setUp() {
        TimeZone.setDefault(TimeZone.getTimeZone("Europe/Rome"))
        Dates.now = { FakeTelegram.NOW * 1000 }
        Backend.reset()
        // The first-start guide has its own test (NewFeaturesTest).
        org.robolectric.RuntimeEnvironment.getApplication().getSharedPreferences("settings", 0).edit().putBoolean("onboarded", true).commit()
    }

    @After
    fun tearDown() = Backend.reset()

    private fun start(auth: Auth = Auth.Ready): MainActivity {
        fake = FakeTelegram(auth)
        Backend.factory = { fake }
        return Robolectric.buildActivity(MainActivity::class.java).setup().get().also { idle() }
    }

    private fun idle() {
        repeat(5) { Thread.sleep(80); shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(500)) }
    }

    private fun shoot(act: MainActivity, name: String) {
        val view = act.window.decorView
        val bmp = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bmp))
        val dir = File("build/screens").apply { mkdirs() }
        File(dir, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun find(v: View, text: String): View? {
        val match = (v is TextView && v.text.toString() == text) || v.contentDescription?.toString() == text
        if (match && v.isClickable) return v
        if (v is ViewGroup) for (i in 0 until v.childCount) find(v.getChildAt(i), text)?.let { return it }
        return null
    }

    private fun field(v: View): EditText? {
        if (v is EditText) return v
        if (v is ViewGroup) for (i in 0 until v.childCount) field(v.getChildAt(i))?.let { return it }
        return null
    }

    private fun texts(v: View): List<String> = when (v) {
        is TextView -> listOf(v.text.toString())
        is ViewGroup -> (0 until v.childCount).flatMap { texts(v.getChildAt(it)) }
        else -> emptyList()
    }

    private fun click(act: MainActivity, text: String) {
        val v = find(act.window.decorView, text) ?: error("no '$text' in ${texts(act.window.decorView)}")
        v.performClick()
        idle()
    }

    private fun type(act: MainActivity, text: String) { field(act.window.decorView)!!.setText(text) }

    @Test
    fun loginWithPhoneCodeAndPassword() {
        val act = start(Auth.WaitPhone)
        assertTrue(act.current is LoginScreen)
        shoot(act, "1_login_phone")
        type(act, "+39 333 123 4567")
        click(act, "Avanti")
        assertTrue((act.current as LoginScreen).auth is Auth.WaitCode)
        type(act, "11111")
        click(act, "Avanti")
        assertTrue(texts(act.window.decorView).contains("Codice errato. Riprova."))
        shoot(act, "2_login_code_error")
        type(act, "12345")
        click(act, "Avanti")
        assertTrue((act.current as LoginScreen).auth is Auth.WaitPassword)
        shoot(act, "3_login_password")
        type(act, "segreta")
        click(act, "Avanti")
        assertTrue(act.current is ChatListScreen)
    }

    @Test
    fun chatListPages() {
        val act = start()
        val list = act.current as ChatListScreen
        assertTrue("rows per page: ${list.perPage}", list.perPage in 5..8)
        // The rows fill the list: no empty band above the page buttons.
        val area = (list.view as android.view.ViewGroup).getChildAt(3) as android.view.ViewGroup
        val used = (0 until area.childCount).sumOf { area.getChildAt(it).height }
        assertTrue("rows ${used}px of ${area.height}px", area.height - used < area.height / list.perPage / 2)
        assertEquals(13, list.total)
        val t = texts(act.window.decorView)
        assertTrue(t.contains("Giulia Bianchi"))
        assertTrue(t.contains("●  35 min"))
        assertTrue(t.contains("Marco: Porto io il pallone nuovo"))
        assertTrue(t.contains("Tu: Ricordati di chiamare la nonna"))
        shoot(act, "4_chats")
        click(act, "Pagina successiva")
        assertEquals(1, list.page)
        shoot(act, "4b_chats_page2")
    }

    @Test
    fun privateChatPagesAndSend() {
        val act = start()
        click(act, "Giulia Bianchi")
        val chat = act.current as ChatScreen
        val t = texts(act.window.decorView)
        assertTrue(t.contains("ultimo accesso alle 11:20"))
        assertTrue(t.contains("Allora ci vediamo alle otto davanti al cinema?"))
        assertTrue(t.contains("•  oggi  •"))
        assertTrue(fake.read.isNotEmpty())
        shoot(act, "5_chat")

        val first = chat.shown
        assertTrue("messages on page 1: $first", first in 3..9)
        click(act, "Messaggi precedenti")
        assertEquals(1, chat.pageIndex)
        assertFalse(texts(act.window.decorView).contains("Allora ci vediamo alle otto davanti al cinema?"))
        assertTrue(texts(act.window.decorView).any { it.endsWith("✓✓") })
        shoot(act, "5b_chat_older")
        click(act, "Messaggi più recenti")
        assertEquals(0, chat.pageIndex)

        type(act, "Perfetto, a dopo!")
        click(act, "Invia")
        assertEquals(1L to "Perfetto, a dopo!", fake.sent.last())
        assertTrue(texts(act.window.decorView).any { it == "Perfetto, a dopo!" })
        shoot(act, "5c_chat_sent")
        click(act, "Indietro")
        assertTrue(act.current is ChatListScreen)
        assertTrue(texts(act.window.decorView).contains("Tu: Perfetto, a dopo!"))
    }

    @Test
    fun groupShowsSenders() {
        val act = start()
        click(act, "Calcetto del giovedì")
        val t = texts(act.window.decorView)
        assertTrue(t.contains("Gruppo · 14 membri"))
        assertTrue(t.contains("Marco Gallo"))
        assertTrue(t.contains("Luca Ferri"))
        shoot(act, "6_group")
    }

    @Test
    fun channelIsReadOnlyWithSponsored() {
        val act = start()
        click(act, "Notizie E Ink")
        val t = texts(act.window.decorView)
        assertTrue(t.contains("Canale · 1840 iscritti"))
        assertTrue(t.contains("Solo lettura"))
        assertTrue(t.contains("Sponsorizzato · Carta Fine"))
        assertTrue(field(act.window.decorView) == null)
        shoot(act, "7_channel")
    }

    @Test
    fun settingsAndLogout() {
        val act = start()
        click(act, "Impostazioni")
        assertTrue(act.current is SettingsScreen)
        shoot(act, "8_settings")
        click(act, "Esci dall'account")
        assertTrue(texts(act.window.decorView).contains("Tocca di nuovo per uscire"))
        click(act, "Tocca di nuovo per uscire")
        assertTrue(act.current is LoginScreen)
    }
}
