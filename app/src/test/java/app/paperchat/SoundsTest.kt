package app.paperchat

import app.paperchat.notify.SoundSynth
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.abs

/** Renders PaperChat's sounds and checks them; the WAV files go to build/sounds/ to be listened to. */
class SoundsTest {
    @Test
    fun soundsAreGeneratedAndClean() {
        val dir = File("build/sounds").apply { mkdirs() }
        SoundSynth.IDS.forEach { id ->
            val s = SoundSynth.render(id)
            val seconds = s.size.toDouble() / SoundSynth.RATE
            assertTrue("$id length $seconds", seconds in 0.2..1.5)
            val peak = s.maxOf { abs(it) }
            assertTrue("$id peak $peak", peak in 0.6f..0.75f)
            // No click at the ends.
            assertTrue("$id starts silent", abs(s.first()) < 0.01f && abs(s.last()) < 0.01f)
            File(dir, "$id.wav").writeBytes(SoundSynth.wav(s))
        }
    }
}
