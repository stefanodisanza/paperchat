package app.paperchat

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.graphics.Bitmap
import android.graphics.Canvas
import android.net.Uri
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.TextView
import app.paperchat.ui.ChatScreen
import app.paperchat.ui.Dates
import app.paperchat.ui.PhotoScreen
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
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
import org.robolectric.shadows.ShadowToast
import java.io.File
import java.util.TimeZone

/** Reply to a single message, save received media to the phone, vibration for new messages. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "it-w320dp-h533dp-port-hdpi")
class ReplySaveVibrateTest {
    private lateinit var fake: FakeTelegram
    private lateinit var act: MainActivity

    /** Stand-in for the phone's media store: keeps what PaperChat writes. */
    class FakeMediaStore : ContentProvider() {
        val saved = mutableListOf<Pair<ContentValues, File>>()
        override fun onCreate() = true
        override fun insert(uri: Uri, values: ContentValues?): Uri {
            val f = File.createTempFile("saved", ".bin")
            saved += ContentValues(values) to f
            return Uri.withAppendedPath(uri, (saved.size - 1).toString())
        }
        override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor =
            ParcelFileDescriptor.open(saved[uri.lastPathSegment!!.toInt()].second, ParcelFileDescriptor.parseMode(mode))
        override fun update(uri: Uri, values: ContentValues?, s: String?, a: Array<out String>?): Int {
            saved[uri.lastPathSegment!!.toInt()].first.putAll(values); return 1
        }
        override fun delete(uri: Uri, s: String?, a: Array<out String>?) = 0
        override fun query(uri: Uri, p: Array<out String>?, s: String?, a: Array<out String>?, o: String?): Cursor? = null
        override fun getType(uri: Uri): String? = null
    }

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

    private fun bubble(text: String) = all(root) { it is TextView && it.isShown && it.text.toString() == text }.first()

    @Test
    fun replyToASingleMessage() {
        click("Giulia Bianchi")
        val chat = act.current as ChatScreen
        val target = "Allora ci vediamo alle otto davanti al cinema?"
        bubble(target).performLongClick(); idle()
        shoot("60_menu_with_reply")
        click("↩ Rispondi")
        assertEquals(target, chat.replyingTo?.text)
        assertTrue(texts().contains("Rispondi a Giulia Bianchi"))
        shoot("61_replying")

        all(root) { it is EditText }.map { it as EditText }.first().setText("Sì, alle otto in punto!")
        click("Invia")
        assertEquals(chat.replyingTo, null)
        assertEquals("Sì, alle otto in punto!", fake.sent.last().second)
        val original = fake.history(1, 0, 40).first { it.text == target }
        assertEquals(original.id, fake.replies.last())
        // The answer shows the quoted message on top of its bubble.
        assertTrue(texts().contains("Sì, alle otto in punto!"))
        assertTrue("quote: ${texts()}", texts().count { it == target } == 2)
        assertTrue(texts().none { it.startsWith("Rispondi a") })
        shoot("62_reply_sent")

        // ✕ (or Back) drops a reply that is not wanted any more.
        bubble("Sì, alle otto in punto!").performLongClick(); idle()
        click("↩ Rispondi")
        click("Annulla risposta")
        assertNull(chat.replyingTo)
        all(root) { it is EditText }.map { it as EditText }.first().setText("Senza risposta")
        click("Invia")
        assertEquals(0L, fake.replies.last())
    }

    @Test
    fun forwardAMessage() {
        click("Giulia Bianchi")
        val target = "Allora ci vediamo alle otto davanti al cinema?"
        bubble(target).performLongClick(); idle()
        // Even rows: Rispondi | Inoltra, Copia | Preferito, Fissa | Chiudi.
        val labels = listOf("↩ Rispondi", "↪ Inoltra", "Copia", "★ Preferito", "📌 Fissa in alto", "Chiudi")
        val tops = labels.map { val p = IntArray(2); view(it).getLocationOnScreen(p); p[1] }
        assertEquals(3, tops.distinct().size)
        click("↪ Inoltra")
        assertTrue(act.current is app.paperchat.ui.ForwardPickerScreen)
        shoot("66_forward_picker")
        click("Calcetto del giovedì")
        assertTrue(act.current is ChatScreen)
        val original = fake.history(1, 0, 40).first { it.text == target }
        assertEquals(Triple(1L, original.id, 2L), fake.forwarded.single())
        assertEquals("Inoltrato a Calcetto del giovedì", ShadowToast.getTextOfLatestToast())
    }

    @Test
    fun saveReceivedMediaToTheGallery() {
        val store = Robolectric.setupContentProvider(FakeMediaStore::class.java, "media")
        click("Giulia Bianchi")
        // The photo with the tickets is a few pages back.
        repeat(4) { if (texts().none { it == "I biglietti" }) click("Messaggi precedenti") }
        val caption = bubble("I biglietti")
        (caption.parent as View).performLongClick(); idle()
        shoot("63_menu_with_save")
        click("⤓ Salva")
        assertEquals("Salvato nella Galleria, album PaperChat", ShadowToast.getTextOfLatestToast())
        val (values, file) = store.saved.single()
        assertEquals("Pictures/PaperChat", values.getAsString(MediaStore.MediaColumns.RELATIVE_PATH))
        assertEquals("image/jpeg", values.getAsString(MediaStore.MediaColumns.MIME_TYPE))
        assertEquals(0, values.getAsInteger(MediaStore.MediaColumns.IS_PENDING))
        assertEquals(File(fake.download(FakeTelegram.PHOTO)!!).length(), file.length())

        // Tapping the photo opens it full screen, with the same "save" icon.
        (caption.parent as View).performClick(); idle()
        assertTrue(act.current is PhotoScreen)
        shoot("64_photo_full_screen")
        click("Salva nel telefono")
        assertEquals(2, store.saved.size)
    }

    @Test
    fun newMessagesVibrate() {
        app.paperchat.notify.Notifier.resetVibration()
        val before = app.paperchat.notify.Notifier.vibrations
        fake.receive(2, "Chi porta il pallone?", "Marco Gallo")
        idle(2)
        assertEquals(before + 1, app.paperchat.notify.Notifier.vibrations)

        click("Impostazioni")
        shoot("65_settings_vibration")
        assertTrue(view("〰 Vibra").isSelected)
        // Turning it off: no vibration for the next messages.
        click("〰 Vibra")
        assertTrue(!view("〰 Vibra").isSelected)
        assertTrue(!app.paperchat.notify.Notifier.vibrateEnabled(act))
        click("☀ Accendi schermo")
        assertTrue(!app.paperchat.notify.Notifier.wakeEnabled(act))
    }
}
