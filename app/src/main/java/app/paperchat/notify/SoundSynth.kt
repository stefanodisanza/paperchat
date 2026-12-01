package app.paperchat.notify

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.random.Random

/**
 * PaperChat's own sounds, made by code (no audio files): filtered noise for paper, decaying tones for chimes.
 * Pure Kotlin, so the same code renders them in the app and in the tests (WAV files in docs/sounds, to listen to).
 */
object SoundSynth {
    const val RATE = 44_100

    /** Sound ids, in the order shown in the picker. [DEFAULT] is the message sound. */
    val IDS = listOf("volo", "accartocciato", "pagina", "matita", "campanella", "goccia")
    const val DEFAULT = "volo"

    fun render(id: String): FloatArray = normalize(when (id) {
        "volo" -> paperPlane()
        "accartocciato" -> crumple()
        "pagina" -> pageTurn()
        "matita" -> pencil()
        "campanella" -> chime()
        "goccia" -> drop()
        else -> paperPlane()
    })

    // ---- The sounds ----

    /**
     * A paper plane flying past: airy noise through a band-pass filter that rises and falls in pitch
     * (it comes closer, then goes), with a light flutter of the paper wings and a soft landing tap.
     */
    private fun paperPlane(): FloatArray {
        val seconds = 0.95
        val n = (RATE * seconds).toInt()
        val out = FloatArray(n)
        val rnd = Random(7)
        val bp = Svf()
        val bp2 = Svf()
        for (i in 0 until n) {
            val t = i.toDouble() / n
            // Pitch of the air: 700 Hz → 2600 Hz at the closest point → 1100 Hz going away.
            val f = if (t < 0.55) 700 + 1900 * smooth(t / 0.55) else 2600 - 1500 * smooth((t - 0.55) / 0.45)
            val noise = rnd.nextDouble(-1.0, 1.0)
            val air = bp.bandPass(noise, f, 2.2) * 0.8 + bp2.bandPass(noise, f * 1.9, 3.0) * 0.35
            // Loudest when closest, quiet at both ends.
            val env = sin(PI * t).pow(1.6) * (if (t < 0.55) 0.6 + 0.4 * t / 0.55 else 1.0 - 0.3 * (t - 0.55) / 0.45)
            val flutter = 1.0 + 0.18 * sin(2 * PI * 22 * t * seconds)
            out[i] = (air * env * flutter).toFloat()
        }
        // Landing: a tiny, soft paper tap.
        mix(out, tap(Random(3), 0.04, 3500.0, 0.25), (n * 0.9).toInt())
        return out
    }

    /** A sheet of paper crumpled in a hand: dense little crackles, more in the middle, bright and dry. */
    private fun crumple(): FloatArray {
        val seconds = 0.75
        val n = (RATE * seconds).toInt()
        val out = FloatArray(n)
        val rnd = Random(11)
        var i = 0
        while (i < n) {
            val t = i.toDouble() / n
            val density = 0.25 + 0.75 * sin(PI * min(1.0, t * 1.15)).pow(0.7)
            mix(out, tap(rnd, rnd.nextDouble(0.002, 0.012), rnd.nextDouble(2500.0, 7000.0),
                rnd.nextDouble(0.25, 1.0) * density), i)
            // Gaps between crackles: short when crumpling hard.
            i += (RATE * rnd.nextDouble(0.003, 0.02) / density).toInt()
        }
        // A soft rustle underneath.
        val hp = Svf()
        val r2 = Random(5)
        for (k in 0 until n) {
            val t = k.toDouble() / n
            out[k] += (hp.bandPass(r2.nextDouble(-1.0, 1.0), 4000.0, 1.0) * 0.12 * sin(PI * t)).toFloat()
        }
        return out
    }

    /** A page turned quickly: a short swish going up. */
    private fun pageTurn(): FloatArray {
        val n = (RATE * 0.38).toInt()
        val out = FloatArray(n)
        val rnd = Random(21)
        val f1 = Svf()
        for (i in 0 until n) {
            val t = i.toDouble() / n
            val f = 900 + 3200 * smooth(t)
            val env = (t / 0.15).coerceAtMost(1.0) * exp(-4.0 * max(0.0, t - 0.15))
            out[i] = (f1.bandPass(rnd.nextDouble(-1.0, 1.0), f, 1.4) * env).toFloat()
        }
        mix(out, tap(Random(2), 0.015, 2500.0, 0.5), (n * 0.82).toInt())
        return out
    }

    /** Two quick pencil strokes on paper. */
    private fun pencil(): FloatArray {
        val n = (RATE * 0.5).toInt()
        val out = FloatArray(n)
        val rnd = Random(31)
        val f = Svf()
        for ((start, len) in listOf(0.0 to 0.17, 0.24 to 0.2)) {
            val s = (start * RATE).toInt()
            val l = (len * RATE).toInt()
            for (k in 0 until l) {
                val t = k.toDouble() / l
                val grain = if (rnd.nextDouble() < 0.35) rnd.nextDouble(-1.0, 1.0) else 0.0
                val env = sin(PI * t).pow(0.6)
                out[s + k] += (f.bandPass(grain, 3200 + 900 * t, 2.5) * env).toFloat()
            }
        }
        return out
    }

    /** A gentle two-note chime (E6, then A6), with a soft overtone. */
    private fun chime(): FloatArray {
        val n = (RATE * 1.1).toInt()
        val out = FloatArray(n)
        for ((start, freq) in listOf(0.0 to 1318.5, 0.13 to 1760.0)) {
            val s = (start * RATE).toInt()
            for (k in 0 until n - s) {
                val t = k.toDouble() / RATE
                val env = (t / 0.004).coerceAtMost(1.0) * exp(-t * 5.5)
                out[s + k] += (env * (sin(2 * PI * freq * t) + 0.25 * sin(2 * PI * freq * 2.76 * t) * exp(-t * 9))).toFloat()
            }
        }
        return out
    }

    /** A water drop: a short tone that glides down. */
    private fun drop(): FloatArray {
        val n = (RATE * 0.3).toInt()
        val out = FloatArray(n)
        var phase = 0.0
        for (k in 0 until n) {
            val t = k.toDouble() / RATE
            val f = 600 + 1100 * exp(-t * 28)
            phase += 2 * PI * f / RATE
            val env = (t / 0.003).coerceAtMost(1.0) * exp(-t * 14)
            out[k] = (sin(phase) * env).toFloat()
        }
        return out
    }

    // ---- Building blocks ----

    /** One short crackle of bright noise with a fast decay. */
    private fun tap(rnd: Random, seconds: Double, freq: Double, gain: Double): FloatArray {
        val n = max(8, (RATE * seconds).toInt())
        val f = Svf()
        return FloatArray(n) { k ->
            val t = k.toDouble() / n
            (f.bandPass(rnd.nextDouble(-1.0, 1.0), freq, 1.5) * gain * exp(-5.0 * t)).toFloat()
        }
    }

    private fun mix(into: FloatArray, sound: FloatArray, at: Int) {
        for (k in sound.indices) if (at + k in into.indices) into[at + k] += sound[k]
    }

    private fun smooth(x: Double): Double { val c = x.coerceIn(0.0, 1.0); return c * c * (3 - 2 * c) }

    /** Peak at -3 dB, with 5 ms fades so it never clicks. */
    private fun normalize(a: FloatArray): FloatArray {
        val peak = a.maxOf { abs(it) }.takeIf { it > 0 } ?: 1f
        val g = 0.707f / peak
        val fade = (RATE * 0.005).toInt()
        for (i in a.indices) {
            val edge = min(1f, min(i, a.size - 1 - i).toFloat() / fade)
            a[i] = a[i] * g * edge
        }
        return a
    }

    /** 16-bit mono PCM WAV. */
    fun wav(samples: FloatArray): ByteArray {
        val data = ByteBuffer.allocate(samples.size * 2).order(ByteOrder.LITTLE_ENDIAN)
        samples.forEach { data.putShort((it.coerceIn(-1f, 1f) * 32767).toInt().toShort()) }
        val h = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
        h.put("RIFF".toByteArray()).putInt(36 + samples.size * 2).put("WAVE".toByteArray())
        h.put("fmt ".toByteArray()).putInt(16).putShort(1).putShort(1).putInt(RATE).putInt(RATE * 2).putShort(2).putShort(16)
        h.put("data".toByteArray()).putInt(samples.size * 2)
        return ByteArrayOutputStream().apply { write(h.array()); write(data.array()) }.toByteArray()
    }

    /** State-variable filter (Chamberlin), enough for shaping noise. */
    private class Svf {
        private var low = 0.0
        private var band = 0.0

        fun bandPass(x: Double, freq: Double, q: Double): Double {
            val f = 2 * sin(PI * min(freq, RATE / 6.0) / RATE)
            val damp = 1.0 / q
            val high = x - low - damp * band
            band += f * high
            low += f * band
            return band
        }
    }
}
