package app.paperchat

import android.Manifest
import android.graphics.Bitmap
import android.graphics.Canvas
import android.location.Location
import android.location.LocationManager
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.ImageView
import android.widget.TextView
import app.paperchat.data.Outgoing
import app.paperchat.ui.ChatScreen
import app.paperchat.ui.Dates
import app.paperchat.ui.LocationScreen
import app.paperchat.ui.MediaCache
import app.paperchat.ui.PollScreen
import app.paperchat.ui.ProfileScreen
import app.paperchat.ui.StickerPlayer
import com.airbnb.lottie.LottieDrawable
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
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
 * The second milestone: profile, emoji and stickers (animated on tap), attachments, voice and round video.
 * Screenshots in app/build/screens/ (9_… onwards).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "it-w320dp-h533dp-port-hdpi")
class FeaturesTest {

    private lateinit var fake: FakeTelegram
    private lateinit var act: MainActivity
    private lateinit var controller: org.robolectric.android.controller.ActivityController<MainActivity>

    /** ValueAnimator.setDurationScale is hidden: the Kompakt sets it to 0 from its settings. */
    private fun animatorScale(v: Float) =
        android.animation.ValueAnimator::class.java.getMethod("setDurationScale", Float::class.javaPrimitiveType).invoke(null, v)

    @Before
    fun setUp() {
        TimeZone.setDefault(TimeZone.getTimeZone("Europe/Rome"))
        Dates.now = { FakeTelegram.NOW * 1000 }
        Backend.reset()
        // The first-start guide has its own test (NewFeaturesTest).
        org.robolectric.RuntimeEnvironment.getApplication().getSharedPreferences("settings", 0).edit().putBoolean("onboarded", true).commit()
        File(System.getProperty("java.io.tmpdir"), "paperchat-fake").deleteRecursively()
        fake = FakeTelegram()
        Backend.factory = { fake }
        controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        act = controller.get()
        idle()
    }

    @After
    fun tearDown() = Backend.reset()

    private fun idle(times: Int = 6) {
        repeat(times) { Thread.sleep(80); shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(400)) }
    }

    private val root get() = act.window.decorView

    private fun shoot(name: String) {
        val bmp = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
        root.draw(Canvas(bmp))
        val dir = File("build/screens").apply { mkdirs() }
        File(dir, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun find(v: View, text: String): View? {
        val match = (v is TextView && v.text.toString() == text) || v.contentDescription?.toString() == text
        if (match && v.isClickable && v.isShown) return v
        if (v is ViewGroup) for (i in 0 until v.childCount) find(v.getChildAt(i), text)?.let { return it }
        return null
    }

    private fun all(v: View, pick: (View) -> Boolean): List<View> =
        (if (pick(v)) listOf(v) else emptyList()) + if (v is ViewGroup) (0 until v.childCount).flatMap { all(v.getChildAt(it), pick) } else emptyList()

    private fun texts(): List<String> = all(root) { it is TextView && it.isShown }.map { (it as TextView).text.toString() }

    private fun click(text: String) {
        val v = find(root, text) ?: error("no '$text' in ${texts()}")
        v.performClick()
        idle()
    }

    private fun field(): EditText = all(root) { it is EditText && it.isShown }.first() as EditText

    private fun chat(title: String): ChatScreen { click(title); return act.current as ChatScreen }

    @Test
    fun mediaInChatAndAnimatedStickerOnTap() {
        chat("Giulia Bianchi")
        shoot("9_chat_media")

        // The .tgs sticker is drawn still, and plays once when tapped.
        val sticker = find(root, "Sticker 😺") as ImageView
        assertNotNull(MediaCache.cached("st|${FakeTelegram.TGS_STICKER.fileId}|${sticker.layoutParams.width}"))
        val before = StickerPlayer.started
        sticker.performClick()
        repeat(20) { if (StickerPlayer.started == before) idle(1) }
        assertEquals("the .tgs animation started", before + 1, StickerPlayer.started)
        idle(6)
        // After one play the still frame is back: no endless animation on E Ink.
        assertTrue(sticker.drawable !is LottieDrawable)

        click("Messaggi precedenti")
        shoot("9b_chat_voice_photo")
        assertTrue("${texts()}", texts().any { it.startsWith("▶ Messaggio vocale · 0:14") })
    }

    @Test
    fun stickersMoveEvenWithSystemAnimationsOff() {
        // The Kompakt sets the animator duration scale to 0: Lottie's own player would stop at once.
        animatorScale(0f)
        try {
            chat("Giulia Bianchi")
            val sticker = find(root, "Sticker 😺") as ImageView
            val before = StickerPlayer.started
            sticker.performClick()
            repeat(30) { if (StickerPlayer.started == before) { Thread.sleep(50); shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(20)) } }
            assertEquals(before + 1, StickerPlayer.started)
            shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(400))
            val d = sticker.drawable as LottieDrawable
            assertTrue("moving: progress ${d.progress}", d.progress > 0.2f && d.progress < 0.9f)
            shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(1500))
            assertTrue(sticker.drawable !is LottieDrawable)
        } finally {
            animatorScale(1f)
        }
    }

    @Test
    fun notificationsPerChatAndClearedWhenRead() {
        val nm = act.getSystemService(android.app.NotificationManager::class.java)
        fake.receive(1, "Sei già arrivato?")
        fake.receive(2, "Chi porta il pallone?", "Marco Gallo")
        idle(2)
        val shown = shadowOf(nm).allNotifications
        assertEquals(2, shown.size)
        val giulia = shown.first { it.extras.getCharSequence(android.app.Notification.EXTRA_TITLE) == "Giulia Bianchi" }
        assertEquals(3, giulia.number)
        assertEquals(android.app.Notification.VISIBILITY_PRIVATE, giulia.visibility)
        // One channel per sound: the system plays PaperChat's sound (a real alert, shown on the lock screen).
        assertEquals("msg2_volo", giulia.channelId)
        val channel = nm.getNotificationChannel("msg2_volo")
        assertTrue(channel.canShowBadge())
        assertNotNull("the channel plays a sound", channel.sound)

        // Opening the chat clears its notification; messages in the open chat do not notify.
        chat("Giulia Bianchi")
        assertEquals(1, shadowOf(nm).allNotifications.size)
        fake.receive(1, "Ok, ti aspetto")
        idle(2)
        assertEquals(1, shadowOf(nm).allNotifications.size)
        // Tapping a notification opens its chat.
        act.back(); idle()
        controller.newIntent(android.content.Intent(act, MainActivity::class.java).putExtra(app.paperchat.notify.Notifier.EXTRA_CHAT, 2L))
        idle()
        assertEquals("Calcetto del giovedì", (act.current as ChatScreen).chat.title)
    }

    @Test
    fun settingsNotificationModes() {
        click("Impostazioni")
        assertTrue(texts().any { it.startsWith("Arrivano subito") })
        shoot("19_settings_notifications")
        click("15 min")
        assertEquals(app.paperchat.notify.NotifyMode.PERIODIC, app.paperchat.notify.NotifyMode.get(act))
        assertTrue(texts().any { it.startsWith("Controllo ogni 15 minuti") })
        click("Sempre")
        assertEquals(app.paperchat.notify.NotifyMode.ALWAYS, app.paperchat.notify.NotifyMode.get(act))
    }

    @Test
    fun sharedMediaTabs() {
        // Slow answers, as on the Kompakt: the page is laid out before the chat is known (it used to loop and crash).
        fake.slowMs = 60
        chat("Giulia Bianchi")
        click("Info")
        find(root, "Media")!!.performClick()
        repeat(8) { idle(2) }
        val s = act.current as app.paperchat.ui.SharedMediaScreen
        assertEquals(app.paperchat.data.SharedKind.PHOTOS, s.kind)
        assertTrue(texts().contains("Foto 14"))
        shoot("20_shared_photos")
        assertTrue("pages: ${texts()}", texts().contains("1 / 3"))
        click("Pagina successiva")
        assertEquals(1, s.page)
        click("File 3")
        assertTrue(texts().contains("📄 Biglietti_cinema.pdf"))
        shoot("21_shared_files")
        click("Link 2")
        assertTrue(texts().contains("🔗 Programmazione – Cinema Odeon"))
        shoot("22_shared_links")
        click("Vocali 3")
        assertTrue(texts().any { it.startsWith("▶ Messaggio vocale") })
        click("Musica 0")
        assertTrue(texts().contains("Niente qui"))
    }

    private fun bubble(text: String): View =
        all(root) { it is TextView && it.text.toString() == text && it.isShown }.firstOrNull() ?: error("no bubble '$text'")

    @Test
    fun starAndPinMessages() {
        val c = chat("Giulia Bianchi")
        // Long press: the message menu.
        bubble("Allora ci vediamo alle otto davanti al cinema?").performLongClick()
        idle()
        assertEquals(ChatScreen.Panel.ACTIONS, c.panel)
        shoot("23_message_menu")
        click("★ Preferito")
        assertEquals(ChatScreen.Panel.NONE, c.panel)
        assertTrue(texts().any { it.endsWith("★") })

        bubble("Allora ci vediamo alle otto davanti al cinema?").performLongClick()
        idle()
        click("📌 Fissa in alto")
        assertEquals(1, c.pinnedList.size)
        assertTrue(texts().contains("📌 Messaggio fissato"))
        shoot("24_pinned_bar")
        click("Messaggi fissati")
        assertTrue(texts().contains("📌 Allora ci vediamo alle otto davanti al cinema?"))
        shoot("25_pinned_list")
        act.back(); idle()

        // Starred messages are in the profile, "Preferiti" tab (instead of GIF).
        click("Info")
        find(root, "Media")!!.performClick()
        repeat(4) { idle(2) }
        click("Preferiti 1")
        assertTrue(texts().contains("★ Allora ci vediamo alle otto davanti al cinema?"))
        shoot("26_starred_tab")
    }

    @Test
    fun launcherIconPreview() {
        // The launcher icon at 3 sizes, square and in a circle mask, for a look before installing.
        val out = Bitmap.createBitmap(3 * 200, 2 * 200, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        c.drawColor(android.graphics.Color.rgb(230, 230, 230))
        val icon = act.getDrawable(R.mipmap.ic_launcher)!!
        listOf(192, 128, 72).forEachIndexed { i, side ->
            for (row in 0..1) {
                val b = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
                val bc = Canvas(b)
                if (row == 1) bc.clipPath(android.graphics.Path().apply { addCircle(side / 2f, side / 2f, side / 2f, android.graphics.Path.Direction.CW) })
                icon.setBounds(0, 0, side, side); icon.draw(bc)
                c.drawBitmap(b, i * 200f + (200 - side) / 2f, row * 200f + (200 - side) / 2f, null)
            }
        }
        File("build/screens").mkdirs()
        File("build/screens/icon.png").outputStream().use { out.compress(Bitmap.CompressFormat.PNG, 100, it) }
        // Store icon: 512×512, full square (the store applies its own mask).
        val store = Bitmap.createBitmap(512, 512, Bitmap.Config.ARGB_8888)
        icon.setBounds(0, 0, 512, 512); icon.draw(Canvas(store))
        File("build/screens/icon_512.png").outputStream().use { store.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    fun squareCropCoordinates() {
        // 640x480 camera frame stored sideways (rotation 90): the upright picture is 480x640, cropped to its middle square.
        val c = app.paperchat.ui.SquareVideo.cropCoords(640, 480, 90)
        val bottomLeft = c[0] to c[1]
        // Same values that produced the correct (checked on the Kompakt) square video.
        assertEquals(0.875f, bottomLeft.first, 1e-4f)
        assertEquals(0f, bottomLeft.second, 1e-4f)
        val plain = app.paperchat.ui.SquareVideo.cropCoords(640, 480, 0)
        assertEquals(0.125f, plain[0], 1e-4f)
        assertEquals(0f, plain[1], 1e-4f)
    }

    @Test
    fun profileFromHeaderAndFromGroupSender() {
        chat("Giulia Bianchi")
        click("Info")
        assertTrue(act.current is ProfileScreen)
        val t = texts()
        assertTrue(t.contains("+39 333 000 1122"))
        assertTrue(t.contains("@giulia.b"))
        assertTrue(t.contains("Lettrice compulsiva 📚 e ciclista urbana"))
        assertTrue(t.contains("14/3"))
        shoot("10_profile")
        act.back(); idle()
        act.back(); idle()

        chat("Calcetto del giovedì")
        shoot("11_group_poll")
        click("Marco Gallo")
        val p = act.current as ProfileScreen
        assertEquals("Marco Gallo", p.profile?.title)
        assertTrue(texts().contains("+39 340 555 0199"))
        click("Messaggio")
        assertEquals("Marco Gallo", (act.current as ChatScreen).chat.title)
    }

    @Test
    fun emojiAndStickersPanel() {
        val c = chat("Giulia Bianchi")
        click("Emoji e sticker")
        assertEquals(ChatScreen.Panel.EMOJI, c.panel)
        click("😃")
        click("😂")
        assertEquals("😃😂", field().text.toString())
        click("Cancella")
        assertEquals("😃", field().text.toString())
        shoot("12_emoji")

        click("Sticker")
        assertTrue(texts().contains("Recenti"))
        shoot("13_stickers")
        click("set ›")
        assertTrue(texts().contains("Gatti di carta"))
        click("Sticker 😺")
        val (chatId, out) = fake.sentOut.last()
        assertEquals(1L, chatId)
        assertTrue(out is Outgoing.Sticker)
        // The emoji button turns into the keyboard one; tapping it closes the panel.
        click("Tastiera")
        assertEquals(ChatScreen.Panel.NONE, c.panel)
    }

    @Test
    fun attachmentsPollAndLocation() {
        val c = chat("Calcetto del giovedì")
        click("Allega")
        assertEquals(ChatScreen.Panel.ATTACH, c.panel)
        listOf("Galleria", "Fotocamera", "File", "Sondaggio", "Posizione", "Contatto").forEach { assertNotNull(it, find(root, it)) }
        shoot("14_attach")

        click("Sondaggio")
        assertTrue(act.current is PollScreen)
        val fields = all(root) { it is EditText }.map { it as EditText }
        fields[0].setText("Pizza dopo la partita?")
        fields[1].setText("Sì\nNo\nSolo una birra")
        click("Sì") // anonymous: yes (already)
        shoot("15_poll")
        click("Crea sondaggio")
        val poll = fake.sentOut.last().second as Outgoing.Poll
        assertEquals(listOf("Sì", "No", "Solo una birra"), poll.options)
        assertTrue(act.current is ChatScreen)

        shadowOf(act.application).grantPermissions(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
        val lm = act.getSystemService(LocationManager::class.java)
        shadowOf(lm).setProviderEnabled(LocationManager.GPS_PROVIDER, true)
        shadowOf(lm).setLastKnownLocation(LocationManager.GPS_PROVIDER, Location(LocationManager.GPS_PROVIDER).apply {
            latitude = 45.46421; longitude = 9.19005; accuracy = 12f; time = System.currentTimeMillis()
        })
        click("Allega")
        click("Posizione")
        assertTrue(act.current is LocationScreen)
        assertTrue(texts().any { it.startsWith("45,46421, 9,19005") })
        shoot("16_location")
        click("Invia la mia posizione")
        val loc = fake.sentOut.last().second as Outgoing.Location
        assertEquals(45.46421, loc.latitude, 1e-6)
    }

    @Test
    fun voiceRecordingAndSwitchToRoundVideo() {
        chat("Giulia Bianchi")
        // Empty field: the button records. Tap switches voice ↔ round video, as in Telegram.
        assertNotNull(find(root, "Messaggio vocale"))
        click("Messaggio vocale")
        assertNotNull(find(root, "Videomessaggio"))
        assertEquals("Tieni premuto ⏺ per un video · tocca per il vocale", org.robolectric.shadows.ShadowToast.getTextOfLatestToast())
        shoot("17_record_video_mode")
        click("Videomessaggio")
        val mic = find(root, "Messaggio vocale")!!

        // Hold to record a voice message, release to send it.
        shadowOf(act.application).grantPermissions(Manifest.permission.RECORD_AUDIO)
        val t0 = SystemClock.uptimeMillis()
        mic.dispatchTouchEvent(MotionEvent.obtain(t0, t0, MotionEvent.ACTION_DOWN, 10f, 10f, 0))
        idle(2)
        assertTrue("recording: ${texts()}", texts().any { it.startsWith("● ") })
        shoot("18_recording_voice")
        idle(4)
        mic.dispatchTouchEvent(MotionEvent.obtain(t0, SystemClock.uptimeMillis(), MotionEvent.ACTION_UP, 10f, 10f, 0))
        idle()
        val voice = fake.sentOut.last().second as Outgoing.Voice
        assertTrue(voice.path.endsWith(".ogg"))

        // Typing turns the button back into "Invia".
        field().setText("ciao")
        assertNotNull(find(root, "Invia"))
    }
}
