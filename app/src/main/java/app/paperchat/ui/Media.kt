package app.paperchat.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.media.MediaMetadataRetriever
import android.media.MediaPlayer
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.LruCache
import android.widget.ImageView
import app.paperchat.data.StickerFormat
import app.paperchat.data.StickerInfo
import app.paperchat.data.Telegram
import app.paperkit.Dither
import app.paperkit.Images
import com.airbnb.lottie.LottieComposition
import com.airbnb.lottie.LottieCompositionFactory
import com.airbnb.lottie.LottieDrawable
import java.io.File
import java.io.FileInputStream
import java.util.zip.GZIPInputStream

/**
 * Telegram files turned into what the Kompakt shows well: 16 grays with dithering, at the size needed.
 * All functions that download or decode block: call them inside PaperActivity.async.
 */
object MediaCache {
    private val cache = LruCache<String, Bitmap>(24)

    fun cached(key: String): Bitmap? = cache.get(key)

    /** Photo, thumbnail or profile picture, dithered, longest side at most [maxSide] px. */
    fun image(tg: Telegram, fileId: Int, maxSide: Int, dither: Boolean = true): Bitmap? {
        if (fileId == 0) return null
        val key = "img|$fileId|$maxSide"
        cache.get(key)?.let { return it }
        val path = tg.download(fileId) ?: return null
        val raw = Images.decode(File(path).readBytes(), maxSide) ?: return null
        return Dither.forInk(raw, dither = dither).also { cache.put(key, it) }
    }

    /** First frame of a sticker of any format, on white. */
    fun stickerStill(tg: Telegram, s: StickerInfo, side: Int): Bitmap? {
        val key = "st|${s.fileId}|$side"
        cache.get(key)?.let { return it }
        val raw: Bitmap? = when (s.format) {
            StickerFormat.WEBP -> tg.download(s.fileId)?.let { Images.decode(File(it).readBytes(), side) }
            StickerFormat.TGS -> tg.download(s.fileId)?.let { path -> lottie(path)?.let { frame(it, 0f, side) } }
            StickerFormat.WEBM -> (if (s.thumbFileId != 0) tg.download(s.thumbFileId)?.let { Images.decode(File(it).readBytes(), side) } else null)
                ?: tg.download(s.fileId)?.let { videoFrame(it, 0, side) }
        }
        // Stickers are drawings: few grays, no dithering noise around the outline.
        return raw?.let { Dither.forInk(it, dither = false, contrast = 1.1f) }?.also { cache.put(key, it) }
    }

    /** A .tgs sticker is a gzipped Lottie animation. */
    fun lottie(path: String): LottieComposition? = runCatching {
        GZIPInputStream(FileInputStream(path)).use { LottieCompositionFactory.fromJsonInputStreamSync(it, path) }
            .also { r -> r.exception?.let { android.util.Log.w("PaperChat", "lottie $path", it) } }.value
    }.onFailure { android.util.Log.w("PaperChat", "lottie $path", it) }.getOrNull()

    fun frame(c: LottieComposition, progress: Float, side: Int): Bitmap {
        val d = LottieDrawable().apply { composition = c; this.progress = progress }
        val bmp = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawColor(Color.WHITE)
        d.setBounds(0, 0, side, side)
        d.draw(canvas)
        return bmp
    }

    /** Frame of a video (round video messages, video stickers), scaled to [side]. */
    fun videoFrame(path: String, timeUs: Long, side: Int): Bitmap? = runCatching {
        MediaMetadataRetriever().use { r ->
            r.setDataSource(path)
            val f = r.getScaledFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, side, side)
            f?.let { onWhite(it) }
        }
    }.getOrNull()

    private fun onWhite(b: Bitmap): Bitmap {
        val out = Bitmap.createBitmap(b.width, b.height, Bitmap.Config.ARGB_8888)
        Canvas(out).apply { drawColor(Color.WHITE); drawBitmap(b, 0f, 0f, null) }
        return out
    }
}

/**
 * Animated stickers on E Ink: still by default; a tap plays the animation once, in grays,
 * then the still frame comes back. One sticker at a time.
 */
object StickerPlayer {
    private val main = Handler(Looper.getMainLooper())
    private var current: ImageView? = null
    private var stopCurrent: (() -> Unit)? = null

    private const val FRAME_MS = 66L

    /** How many animations started (for tests and diagnostics). */
    var started = 0
        private set

    private val gray = ColorMatrixColorFilter(ColorMatrix().apply { setSaturation(0f) })

    fun stop() {
        stopCurrent?.invoke()
        stopCurrent = null
        current = null
    }

    /** [path] is the downloaded sticker; [still] is shown again at the end. Call on the main thread. */
    fun play(view: ImageView, s: StickerInfo, path: String, still: Bitmap) {
        stop()
        current = view
        when (s.format) {
            StickerFormat.TGS -> Thread {
                val c = MediaCache.lottie(path) ?: return@Thread
                main.post {
                    if (current !== view) return@post
                    // The Kompakt turns system animations off (animator scale 0): Lottie's own player
                    // would end at once. Frames are advanced here instead, about 15 a second.
                    val d = LottieDrawable().apply { composition = c; colorFilter = gray; progress = 0f }
                    view.setImageDrawable(d)
                    val begin = SystemClock.uptimeMillis()
                    val length = c.duration.toLong().coerceAtLeast(300)
                    var running = true
                    val tick = object : Runnable {
                        override fun run() {
                            if (!running || current !== view) return
                            val p = (SystemClock.uptimeMillis() - begin).toFloat() / length
                            if (p >= 1f) { running = false; view.setImageBitmap(still); current = null; stopCurrent = null; return }
                            d.progress = p
                            main.postDelayed(this, FRAME_MS)
                        }
                    }
                    stopCurrent = { running = false; view.setImageBitmap(still) }
                    started++
                    main.postDelayed(tick, FRAME_MS)
                }
            }.start()
            StickerFormat.WEBM -> {
                // Video stickers: about 10 frames a second, decoded one at a time (little memory).
                var running = true
                stopCurrent = { running = false; view.setImageBitmap(still) }
                started++
                Thread {
                    runCatching {
                        MediaMetadataRetriever().use { r ->
                            r.setDataSource(path)
                            val ms = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 3000
                            var t = 0L
                            while (running && t <= ms) {
                                val f = r.getScaledFrameAtTime(t * 1000, MediaMetadataRetriever.OPTION_CLOSEST, still.width, still.height)
                                if (f != null) {
                                    val g = Dither.forInk(f, dither = false, contrast = 1.1f)
                                    main.post { if (running && current === view) view.setImageBitmap(g) }
                                }
                                Thread.sleep(FRAME_MS)
                                t += FRAME_MS
                            }
                        }
                    }
                    main.post { if (current === view) { view.setImageBitmap(still); current = null; stopCurrent = null } }
                }.start()
            }
            StickerFormat.WEBP -> current = null
        }
    }
}

/** Voice messages: one at a time, with the system player (Opus in OGG is supported since Android 10). */
object VoicePlayer {
    private var player: MediaPlayer? = null
    var playingFileId = 0
        private set
    private var onEnd: (() -> Unit)? = null

    fun play(fileId: Int, path: String, done: () -> Unit) {
        stop()
        playingFileId = fileId
        onEnd = done
        player = MediaPlayer().apply {
            setDataSource(path)
            setOnCompletionListener { stop() }
            prepare()
            start()
        }
    }

    fun stop() {
        player?.runCatching { stop(); release() }
        player = null
        playingFileId = 0
        val cb = onEnd
        onEnd = null
        cb?.invoke()
    }
}
