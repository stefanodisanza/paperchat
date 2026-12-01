package app.paperchat.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.SurfaceTexture
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest
import android.media.MediaMetadataRetriever
import android.media.MediaRecorder
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import android.util.Size
import android.view.Surface
import android.view.TextureView
import java.io.File
import kotlin.math.max
import kotlin.math.min

@Suppress("DEPRECATION")
private fun newRecorder(context: Context) =
    if (android.os.Build.VERSION.SDK_INT >= 31) MediaRecorder(context) else MediaRecorder()

/**
 * Voice messages as Telegram wants them: Opus in OGG, mono, plus a 5-bit waveform of 100 samples
 * (the bars drawn in the bubble).
 */
class VoiceRecorder(private val context: Context) {
    private var recorder: MediaRecorder? = null
    private var started = 0L
    private val levels = mutableListOf<Int>()
    private var sampler: Thread? = null
    lateinit var file: File
        private set

    fun start() {
        file = File(context.cacheDir, "voice-${System.currentTimeMillis()}.ogg")
        recorder = newRecorder(context).apply {
            setAudioSource(MediaRecorder.AudioSource.MIC)
            setOutputFormat(MediaRecorder.OutputFormat.OGG)
            setAudioEncoder(MediaRecorder.AudioEncoder.OPUS)
            setAudioChannels(1)
            setAudioSamplingRate(48_000)
            setAudioEncodingBitRate(32_000)
            setOutputFile(file.absolutePath)
            prepare()
            start()
        }
        started = SystemClock.elapsedRealtime()
        levels.clear()
        sampler = Thread {
            while (recorder != null) {
                runCatching { recorder?.maxAmplitude }.getOrNull()?.let { synchronized(levels) { levels += it } }
                try { Thread.sleep(60) } catch (e: InterruptedException) { break }
            }
        }.apply { start() }
    }

    val seconds get() = ((SystemClock.elapsedRealtime() - started) / 1000).toInt()

    /** Stops; returns false (and deletes the file) when [keep] is false or the recording is too short. */
    fun stop(keep: Boolean): Boolean {
        val ms = SystemClock.elapsedRealtime() - started
        val ok = runCatching { recorder?.stop() }.isSuccess
        recorder?.release()
        recorder = null
        sampler?.interrupt()
        if (!keep || !ok || ms < 700) { file.delete(); return false }
        return true
    }

    fun waveform(): ByteArray = synchronized(levels) { Waveform.pack(levels) }
}

object Waveform {
    /** 100 values of 0..31 packed in 5 bits each (63 bytes), as Telegram's apps do. */
    fun pack(levels: List<Int>, count: Int = 100): ByteArray {
        if (levels.isEmpty()) return ByteArray(0)
        val peak = max(1, levels.max())
        val values = IntArray(count) { i ->
            val from = i * levels.size / count
            val to = max(from + 1, (i + 1) * levels.size / count)
            val v = levels.subList(min(from, levels.size - 1), min(to, levels.size)).max()
            (v * 31 / peak).coerceIn(0, 31)
        }
        val out = ByteArray((count * 5 + 7) / 8)
        values.forEachIndexed { i, v ->
            val bit = i * 5
            val byte = bit / 8
            val shift = bit % 8
            val word = v shl shift
            out[byte] = (out[byte].toInt() or (word and 0xFF)).toByte()
            if (byte + 1 < out.size) out[byte + 1] = (out[byte + 1].toInt() or ((word shr 8) and 0xFF)).toByte()
        }
        return out
    }
}

/**
 * Round video messages: camera preview in a circle and an MP4 (H.264 + AAC) up to 60 seconds.
 * Uses the front camera when there is one, the back one otherwise.
 */
class VideoNoteRecorder(private val context: Context, private val preview: TextureView) {
    private val thread = HandlerThread("videonote").apply { start() }
    private val handler = Handler(thread.looper)
    private var camera: CameraDevice? = null
    private var session: CameraCaptureSession? = null
    private var recorder: MediaRecorder? = null
    private var started = 0L
    lateinit var file: File
        private set
    var length = 0
        private set

    val seconds get() = ((SystemClock.elapsedRealtime() - started) / 1000).toInt()

    @SuppressLint("MissingPermission") // asked by MainActivity before starting
    fun start(onError: (Throwable) -> Unit) {
        val cm = context.getSystemService(CameraManager::class.java)
        val id = cm.cameraIdList.firstOrNull {
            cm.getCameraCharacteristics(it).get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_FRONT
        } ?: cm.cameraIdList.firstOrNull() ?: return onError(IllegalStateException("no camera"))
        val ch = cm.getCameraCharacteristics(id)
        val front = ch.get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_FRONT
        val map = ch.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)!!
        val size = pickSize(map.getOutputSizes(MediaRecorder::class.java))
        length = min(size.width, size.height)
        val sensor = ch.get(CameraCharacteristics.SENSOR_ORIENTATION) ?: 0
        // The preview fills the circle without stretching: scale the longer side, crop the rest.
        val turned = sensor % 180 != 0
        val bw = (if (turned) size.height else size.width).toFloat()
        val bh = (if (turned) size.width else size.height).toFloat()
        preview.post {
            val m = android.graphics.Matrix()
            val short = minOf(bw, bh)
            m.setScale(bw / short, bh / short, preview.width / 2f, preview.height / 2f)
            preview.setTransform(m)
        }

        file = File(context.cacheDir, "videonote-${System.currentTimeMillis()}.mp4")
        val rec = newRecorder(context).apply {
            setAudioSource(MediaRecorder.AudioSource.MIC)
            setVideoSource(MediaRecorder.VideoSource.SURFACE)
            setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            setVideoEncoder(MediaRecorder.VideoEncoder.H264)
            setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            setVideoSize(size.width, size.height)
            setVideoFrameRate(30)
            setVideoEncodingBitRate(1_000_000)
            setAudioEncodingBitRate(64_000)
            setAudioSamplingRate(44_100)
            setMaxDuration(60_000)
            setOrientationHint(if (front) (360 - sensor) % 360 else sensor)
            setOutputFile(file.absolutePath)
            prepare()
        }
        recorder = rec

        cm.openCamera(id, object : CameraDevice.StateCallback() {
            override fun onOpened(device: CameraDevice) {
                camera = device
                val tex = preview.surfaceTexture ?: SurfaceTexture(0)
                tex.setDefaultBufferSize(size.width, size.height)
                val surfaces = listOf(Surface(tex), rec.surface)
                @Suppress("DEPRECATION")
                device.createCaptureSession(surfaces, object : CameraCaptureSession.StateCallback() {
                    override fun onConfigured(s: CameraCaptureSession) {
                        session = s
                        val req = device.createCaptureRequest(CameraDevice.TEMPLATE_RECORD).apply { surfaces.forEach { addTarget(it) } }
                        s.setRepeatingRequest(req.build(), null, handler)
                        rec.start()
                        started = SystemClock.elapsedRealtime()
                    }
                    override fun onConfigureFailed(s: CameraCaptureSession) = onError(IllegalStateException("camera session"))
                }, handler)
            }
            override fun onDisconnected(device: CameraDevice) { device.close() }
            override fun onError(device: CameraDevice, error: Int) { device.close(); onError(IllegalStateException("camera $error")) }
        }, handler)
    }

    /** Square when the camera offers it (Telegram shows video messages as circles), otherwise about 480p. */
    private fun pickSize(sizes: Array<Size>): Size =
        sizes.filter { it.width == it.height && it.width in 240..640 }.maxByOrNull { it.width }
            ?: sizes.filter { min(it.width, it.height) in 360..720 }.minByOrNull { it.width * it.height }
            ?: sizes.minBy { it.width * it.height }

    fun stop(keep: Boolean): Boolean {
        val ms = if (started == 0L) 0 else SystemClock.elapsedRealtime() - started
        val ok = runCatching { recorder?.stop() }.isSuccess
        recorder?.release()
        recorder = null
        runCatching { session?.close() }
        runCatching { camera?.close() }
        thread.quitSafely()
        if (!keep || !ok || ms < 1000) { if (::file.isInitialized) file.delete(); return false }
        return true
    }

    /** Small JPEG of the first frame of [video], sent as the thumbnail. */
    fun thumbnail(video: File = file): String? = runCatching {
        MediaMetadataRetriever().use { r ->
            r.setDataSource(video.absolutePath)
            val f = r.getScaledFrameAtTime(0, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, 160, 160) ?: return null
            val out = File(context.cacheDir, file.nameWithoutExtension + ".jpg")
            out.outputStream().use { f.compress(Bitmap.CompressFormat.JPEG, 80, it) }
            out.absolutePath
        }
    }.getOrNull()
}
