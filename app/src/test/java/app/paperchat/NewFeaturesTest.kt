package app.paperchat

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.TextView
import app.paperchat.data.MUTE_FOREVER
import app.paperchat.notify.SoundPlayer
import app.paperchat.ui.ChatListScreen
import app.paperchat.ui.ChatOptionsScreen
import app.paperchat.ui.ChatScreen
import app.paperchat.ui.Dates
import app.paperchat.ui.LoginScreen
import app.paperchat.ui.NewGroupScreen
import app.paperchat.ui.OnboardingScreen
import app.paperchat.ui.SoundPickerScreen
import app.paperchat.ui.TopicsScreen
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

/** Third milestone: archive, mute, sounds, groups and topics, first-start guide, full history. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "it-w320dp-h533dp-port-hdpi")
class NewFeaturesTest {
    private lateinit var fake: FakeTelegram
    private lateinit var act: MainActivity

    @Before
    fun setUp() {
        TimeZone.setDefault(TimeZone.getTimeZone("Europe/Rome"))
        Dates.now = { FakeTelegram.NOW * 1000 }
        Backend.reset()
    }

    @After
    fun tearDown() = Backend.reset()

    private fun start(auth: app.paperchat.data.Auth = app.paperchat.data.Auth.Ready, onboarded: Boolean = true) {
        RuntimeEnvironment.getApplication().getSharedPreferences("settings", 0).edit().putBoolean("onboarded", onboarded).commit()
        fake = FakeTelegram(auth)
        Backend.factory = { fake }
        act = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        idle()
    }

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

    /** Clickable view whose text or description contains [text]. */
    private fun view(text: String): View = all(root) {
        it.isShown && it.isClickable && ((it is TextView && it.text.toString().contains(text)) || it.contentDescription?.toString()?.contains(text) == true)
    }.firstOrNull() ?: error("no '$text' in ${texts()}")

    private fun click(text: String) { view(text).performClick(); idle() }
    private fun hold(text: String) { view(text).performLongClick(); idle() }

    @Test
    fun firstStartGuide() {
        start(app.paperchat.data.Auth.WaitPhone, onboarded = false)
        assertTrue(act.current is OnboardingScreen)
        assertTrue(texts().contains("Benvenuto in PaperChat"))
        shoot("30_guide_1")
        repeat(4) { click("Pagina successiva") }
        assertEquals(4, (act.current as OnboardingScreen).index)
        shoot("31_guide_5")
        click("Inizia")
        assertTrue(act.current is LoginScreen)
    }

    @Test
    fun archiveAndMuteFromTheChatList() {
        start()
        hold("Mamma")
        assertTrue(act.current is ChatOptionsScreen)
        assertTrue(texts().contains("Notifiche attive"))
        click("8 ore")
        assertEquals(8 * 3600, fake.chat(4)!!.mutedFor)
        assertTrue(texts().any { it.startsWith("Silenziata fino a") })
        click("Sempre")
        assertEquals(MUTE_FOREVER, fake.chat(4)!!.mutedFor)
        assertTrue(texts().contains("Silenziata per sempre"))
        shoot("32_chat_options")
        click("Archivia la chat")
        assertTrue(fake.chat(4)!!.archived)
        act.back(); idle()
        assertTrue(texts().none { it.startsWith("Mamma") })
        click("🗄 Archivio · 1")
        assertTrue((act.current as ChatListScreen).archive)
        assertTrue(texts().contains("Mamma  🔕"))
        shoot("33_archive")
        hold("Mamma")
        click("Riattiva le notifiche")
        click("Togli dall'archivio")
        assertEquals(0, fake.chat(4)!!.mutedFor)
        assertTrue(!fake.chat(4)!!.archived)
    }

    @Test
    fun soundPerChatAndDefault() {
        start()
        hold("Giulia Bianchi")
        click("Suoneria: Predefinito (Aeroplano di carta)")
        assertTrue(act.current is SoundPickerScreen)
        shoot("34_sound_picker")
        click("Foglio accartocciato")
        assertEquals("accartocciato", SoundPlayer.chatSound(act, 1))
        assertEquals("accartocciato", SoundPlayer.forChat(act, 1))
        assertEquals("volo", SoundPlayer.forChat(act, 2))
        // The sound files are generated by code the first time they are needed.
        assertTrue(File(act.filesDir, "sounds/accartocciato-v1.wav").length() > 10_000)
        // A message arriving plays the chat's sound: its WAV is ready.
        act.getSystemService(android.media.AudioManager::class.java).ringerMode = android.media.AudioManager.RINGER_MODE_NORMAL
        fake.receive(2, "Chi porta il pallone?", "Marco Gallo")
        idle()
        assertEquals(1, shadowOf(act.getSystemService(android.app.NotificationManager::class.java)).allNotifications.size)
        idle()
        assertTrue(File(act.filesDir, "sounds/volo-v1.wav").exists())
    }

    @Test
    fun newGroupWithTopics() {
        start()
        // "+" opens "Nuova chat", which starts with "Nuovo gruppo".
        click("Nuova chat")
        click("Nuovo gruppo")
        assertTrue(act.current is NewGroupScreen)
        click("☐  Giulia Bianchi")
        click("☐  Marco Gallo")
        shoot("35_new_group_members")
        click("Avanti (2)")
        (all(root) { it is EditText }.first() as EditText).setText("Gita in montagna")
        click("Sì")
        shoot("36_new_group_name")
        click("Crea gruppo")
        assertEquals(Triple("Gita in montagna", listOf(101L, 202L), true), fake.created)
        val topics = act.current as TopicsScreen
        assertTrue(texts().contains("# Generale"))

        click("Nuovo topic")
        (all(root) { it is EditText }.first() as EditText).setText("Orari")
        click("Crea topic")
        val chat = act.current as ChatScreen
        assertEquals("Orari", chat.topic?.name)
        assertTrue(texts().contains("Topic · Gita in montagna"))
        (all(root) { it is EditText && it.isShown }.first() as EditText).setText("Partenza alle 7?")
        click("Invia")
        assertEquals(chat.topic!!.id, fake.sentTopics.last())
        act.back(); idle()
        assertTrue(act.current === topics)
        assertTrue(texts().contains("# Orari"))
        hold("# Orari")
        click("Chiudi topic")
        assertTrue(fake.topics(20).first { it.name == "Orari" }.closed)
        assertTrue(texts().contains("# Orari 🔒"))
        shoot("37_topics")
    }

    @Test
    fun wholeHistoryLoadsEvenWithShortAnswers() {
        start()
        // TDLib often answers with fewer messages than asked: older pages must keep coming.
        fake.maxPerCall = 3
        click("Giulia Bianchi")
        val chat = act.current as ChatScreen
        repeat(12) { if (!texts().contains("Hai finito il libro che ti ho prestato?")) click("Messaggi precedenti") }
        assertTrue("first message reached: ${texts()}", texts().contains("Hai finito il libro che ti ho prestato?"))
        assertTrue(chat.pageIndex > 0)
    }
}
