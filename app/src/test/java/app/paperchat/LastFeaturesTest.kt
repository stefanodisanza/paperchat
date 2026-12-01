package app.paperchat

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.TextView
import app.paperchat.data.Birthday
import app.paperchat.ui.ChatListScreen
import app.paperchat.ui.ChatScreen
import app.paperchat.ui.ContactsScreen
import app.paperchat.ui.Dates
import app.paperchat.ui.EmojiStatusScreen
import app.paperchat.ui.MyProfileScreen
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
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

/** Last milestone: bottom tabs, new chat, contacts, personal profile, emoji status, English. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "it-w320dp-h533dp-port-hdpi")
class LastFeaturesTest {
    private lateinit var fake: FakeTelegram
    private lateinit var act: MainActivity

    @Before
    fun setUp() {
        TimeZone.setDefault(TimeZone.getTimeZone("Europe/Rome"))
        Dates.now = { FakeTelegram.NOW * 1000 }
        Backend.reset()
        RuntimeEnvironment.getApplication().getSharedPreferences("settings", 0).edit().putBoolean("onboarded", true).commit()
        fake = FakeTelegram()
        Backend.factory = { fake }
        act = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        idle()
    }

    @After
    fun tearDown() = Backend.reset()

    private fun idle(times: Int = 6) = repeat(times) { Thread.sleep(60); shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(400)) }
    private val root get() = act.window.decorView

    private fun shoot(name: String) {
        val bmp = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
        root.draw(Canvas(bmp))
        File("build/screens").mkdirs()
        File("build/screens/$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun all(v: View, pick: (View) -> Boolean): List<View> =
        (if (pick(v)) listOf(v) else emptyList()) + if (v is ViewGroup) (0 until v.childCount).flatMap { all(v.getChildAt(it), pick) } else emptyList()

    private fun texts() = all(root) { it is TextView && it.isShown }.map { (it as TextView).text.toString() }

    private fun view(text: String): View = all(root) {
        it.isShown && it.isClickable && ((it is TextView && it.text.toString() == text) || it.contentDescription?.toString() == text)
    }.firstOrNull() ?: error("no '$text' in ${texts()}")

    private fun click(text: String) { view(text).performClick(); idle() }
    private fun fields() = all(root) { it is EditText && it.isShown }.map { it as EditText }

    @Test
    fun bottomTabsSwitchBetweenChatsContactsAndProfile() {
        assertTrue(act.current is ChatListScreen)
        assertTrue(view("Chat").isSelected)
        shoot("40_tabs_chats")
        click("Contatti")
        assertTrue(act.current is ContactsScreen)
        assertTrue(texts().contains("Giulia Bianchi"))
        shoot("41_contacts")
        click("Profilo")
        assertTrue(act.current is MyProfileScreen)
        assertEquals(1, act.depth)
        click("Chat")
        assertTrue(act.current is ChatListScreen)
    }

    @Test
    fun plusStartsANewChatByContactOrUsername() {
        click("Nuova chat")
        assertTrue(act.current is ContactsScreen)
        assertTrue(texts().any { it.contains("Nuovo gruppo") })
        shoot("42_new_chat")
        click("Sara Conti")
        assertTrue(act.current is ChatScreen)
        act.back(); idle()
        click("Nuova chat")
        fields().first().setText("@sara")
        click("Cerca")
        assertEquals("Sara Conti", (act.current as ChatScreen).chat.title)
    }

    @Test
    fun personalProfileEditing() {
        click("Profilo")
        val t = texts()
        assertTrue(t.contains("+39 333 999 0000"))
        assertTrue(t.contains("@stefano_e_ink"))
        assertTrue(t.contains("Scrivo su carta elettronica"))
        assertTrue(t.contains("31/5/1992"))
        shoot("43_my_profile")

        click("Bio")
        fields().first().setText("Telegram su E Ink")
        click("Salva")
        assertEquals("Telegram su E Ink", fake.myProfile.bio)
        assertTrue(texts().contains("Telegram su E Ink"))

        click("Compleanno")
        val f = fields()
        f[0].setText("32"); f[1].setText("5")
        click("Salva")
        assertEquals(Birthday(31, 5, 1992), fake.myProfile.birthday) // refused: day 32
        act.back(); idle()
        click("Compleanno")
        fields()[0].setText("1"); fields()[1].setText("6"); fields()[2].setText("")
        click("Salva")
        assertEquals(Birthday(1, 6, 0), fake.myProfile.birthday)

        click("Nome utente")
        fields().first().setText("paperchat_fan")
        click("Salva")
        assertEquals("paperchat_fan", fake.myProfile.username)
        assertTrue(view("Cambia foto").isEnabled)
    }

    @Test
    fun emojiStatusInsteadOfTheStar() {
        click("Profilo")
        click("Stato emoji")
        assertTrue(act.current is EmojiStatusScreen)
        repeat(3) { idle() }
        shoot("44_emoji_status")
        click("8 ore")
        view("Stato emoji ⭐").performClick(); idle()
        assertEquals(9000L to 8 * 3600, fake.statusSet)
        assertTrue(act.current is MyProfileScreen)
    }

    @Test
    fun telegramCallScreen() {
        shadowOf(act.application).grantPermissions(android.Manifest.permission.RECORD_AUDIO)
        click("Giulia Bianchi")
        click("Chiama")
        assertTrue(fake.callLog.contains("start 101"))
        assertTrue(act.current is app.paperchat.ui.CallScreen)
        assertTrue(texts().contains("Squilla…"))
        shoot("47_call_outgoing")
        click("Riaggancia")
        assertTrue(fake.callLog.contains("hangup 77"))
        assertTrue(texts().contains("Chiamata terminata"))
        idle(10)
        assertTrue(act.current !is app.paperchat.ui.CallScreen)

        // Incoming call: full screen with Answer / Decline.
        fake.listeners.emit(app.paperchat.data.Event.CallChanged(app.paperchat.data.CallInfo(78, 202, "Marco Gallo", false,
            app.paperchat.data.CallPhase.INCOMING)))
        idle()
        assertTrue(act.current is app.paperchat.ui.CallScreen)
        assertTrue(texts().contains("Chiamata in arrivo"))
        shoot("48_call_incoming")
        fake.listeners.emit(app.paperchat.data.Event.CallChanged(app.paperchat.data.CallInfo(78, 202, "Marco Gallo", false,
            app.paperchat.data.CallPhase.READY, emojis = listOf("🐱", "🚲", "🍕", "🎈"))))
        idle()
        assertTrue(texts().contains("🐱 🚲 🍕 🎈"))
        shoot("49_call_connected")
        click("Riaggancia")
        idle(10)
    }

    @Test
    fun reactionsOnMessages() {
        click("Giulia Bianchi")
        val bubble = all(root) { it is TextView && it.text.toString() == "Allora ci vediamo alle otto davanti al cinema?" }.first()
        bubble.performLongClick(); idle()
        shoot("50_reaction_menu")
        click("Reazione ❤️")
        assertTrue("chip: ${texts()}", texts().contains("❤️"))
        shoot("51_reaction_chip")
        // Tapping my reaction removes it.
        view("❤️ 1").performClick(); idle()
        assertTrue(texts().none { it == "❤️" })
    }

    @Test
    fun settingsScreenFits() {
        click("Impostazioni")
        shoot("52_settings")
        // The last button is inside the screen (no scrolling on E Ink).
        val out = view("Esci dall'account")
        val pos = IntArray(2); out.getLocationOnScreen(pos)
        assertTrue("logout at ${pos[1]} + ${out.height} of ${root.height}", pos[1] + out.height <= root.height)
    }

    @Test
    fun englishFromSettings() {
        click("Impostazioni")
        click("English")
        idle()
        val a = act
        assertEquals("en", Lang.get(a))
        // The activity is rebuilt in English.
        val again = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        act = again
        idle()
        assertTrue("english: ${texts()}", texts().contains("Chats"))
        shoot("45_english_chats")
        click("Profile")
        assertTrue(texts().contains("Username"))
        shoot("46_english_profile")
        Lang.set(again, Lang.AUTO)
    }
}
