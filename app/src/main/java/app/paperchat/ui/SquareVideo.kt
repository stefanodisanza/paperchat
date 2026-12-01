package app.paperchat.ui

import android.graphics.SurfaceTexture
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaMuxer
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLExt
import android.opengl.EGLSurface
import android.opengl.GLES11Ext
import android.opengl.GLES20
import android.os.Handler
import android.os.HandlerThread
import android.util.Log
import android.view.Surface
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import kotlin.math.min

/**
 * Turns a camera recording into what Telegram expects for a round video message:
 * a square H.264 video, already upright (no rotation flag), centre-cropped, with the original audio.
 *
 * Cameras rarely record square video, and a rectangular file sent as a video message is shown by
 * Telegram as an ordinary (vertical) video. The frames go through the hardware decoder, a GL quad
 * that crops and rotates them, and the hardware encoder.
 */
object SquareVideo {
    private const val TAG = "PaperChat"
    private const val TIMEOUT_US = 10_000L

    /** [side] px square (Telegram's apps use 384–400). Returns false if the device cannot do it. */
    /** Why the last crop failed (diagnostics). */
    var lastError: String = ""
        private set

    fun crop(input: File, output: File, side: Int = 384): Boolean = runCatching { transcode(input, output, side) }
        .onFailure { Log.w(TAG, "square video", it); lastError = it.stackTraceToString().take(1500); output.delete() }
        .getOrDefault(false)

    private fun transcode(input: File, output: File, side: Int): Boolean {
        val extractor = MediaExtractor().apply { setDataSource(input.absolutePath) }
        val videoTrack = (0 until extractor.trackCount).first { extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)!!.startsWith("video/") }
        val audioTrack = (0 until extractor.trackCount).firstOrNull { extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)!!.startsWith("audio/") }
        val inFormat = extractor.getTrackFormat(videoTrack)
        val width = inFormat.getInteger(MediaFormat.KEY_WIDTH)
        val height = inFormat.getInteger(MediaFormat.KEY_HEIGHT)
        val rotation = rotationOf(input, inFormat)
        // The decoder must not rotate on its own: the GL quad does it, together with the crop.
        inFormat.setInteger(MediaFormat.KEY_ROTATION, 0)
        extractor.selectTrack(videoTrack)

        val encoder = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
        encoder.configure(MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, side, side).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
            setInteger(MediaFormat.KEY_BIT_RATE, 900_000)
            setInteger(MediaFormat.KEY_FRAME_RATE, 30)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
        }, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        val gl = Gl(encoder.createInputSurface())
        encoder.start()

        val decoder = MediaCodec.createDecoderByType(inFormat.getString(MediaFormat.KEY_MIME)!!)
        decoder.configure(inFormat, gl.decoderSurface, null, 0)
        decoder.start()

        val muxer = MediaMuxer(output.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        val audioFormat = audioTrack?.let { MediaExtractor().apply { setDataSource(input.absolutePath) }.getTrackFormat(it) }
        var muxVideo = -1
        var muxAudio = -1
        var muxing = false
        val info = MediaCodec.BufferInfo()
        val texCoords = cropCoords(width, height, rotation)

        fun drainEncoder(endOfStream: Boolean): Boolean {
            while (true) {
                val i = encoder.dequeueOutputBuffer(info, if (endOfStream) TIMEOUT_US else 0)
                when {
                    i == MediaCodec.INFO_TRY_AGAIN_LATER -> if (!endOfStream) return false
                    i == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        muxVideo = muxer.addTrack(encoder.outputFormat)
                        if (audioFormat != null) muxAudio = muxer.addTrack(audioFormat)
                        muxer.start()
                        muxing = true
                    }
                    i >= 0 -> {
                        val buf = encoder.getOutputBuffer(i)!!
                        if (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0) info.size = 0
                        if (info.size > 0 && muxing) {
                            buf.position(info.offset); buf.limit(info.offset + info.size)
                            muxer.writeSampleData(muxVideo, buf, info)
                        }
                        encoder.releaseOutputBuffer(i, false)
                        if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) return true
                    }
                }
            }
        }

        var inputDone = false
        var decodeDone = false
        var encodeDone = false
        while (!encodeDone) {
            if (!inputDone) {
                val i = decoder.dequeueInputBuffer(TIMEOUT_US)
                if (i >= 0) {
                    val n = extractor.readSampleData(decoder.getInputBuffer(i)!!, 0)
                    if (n < 0) {
                        decoder.queueInputBuffer(i, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                        inputDone = true
                    } else {
                        decoder.queueInputBuffer(i, 0, n, extractor.sampleTime, 0)
                        extractor.advance()
                    }
                }
            }
            if (!decodeDone) {
                val o = decoder.dequeueOutputBuffer(info, TIMEOUT_US)
                if (o >= 0) {
                    val render = info.size > 0
                    val pts = info.presentationTimeUs
                    val eos = info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
                    decoder.releaseOutputBuffer(o, render)
                    if (render) {
                        gl.awaitFrame()
                        gl.draw(side, texCoords)
                        gl.swap(pts * 1000)
                    }
                    if (eos) { encoder.signalEndOfInputStream(); decodeDone = true }
                }
            }
            encodeDone = drainEncoder(decodeDone)
        }

        // Audio as it was (AAC), copied sample by sample.
        if (audioTrack != null && muxing) {
            val a = MediaExtractor().apply { setDataSource(input.absolutePath); selectTrack(audioTrack) }
            val buf = ByteBuffer.allocate(256 * 1024)
            while (true) {
                val n = a.readSampleData(buf, 0)
                if (n < 0) break
                info.set(0, n, a.sampleTime, if (a.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC != 0) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0)
                muxer.writeSampleData(muxAudio, buf, info)
                a.advance()
            }
            a.release()
        }

        decoder.stop(); decoder.release()
        encoder.stop(); encoder.release()
        gl.release()
        extractor.release()
        if (muxing) muxer.stop()
        muxer.release()
        return muxing && output.length() > 0
    }

    private fun rotationOf(file: File, format: MediaFormat): Int {
        if (format.containsKey(MediaFormat.KEY_ROTATION)) return format.getInteger(MediaFormat.KEY_ROTATION)
        return runCatching {
            MediaMetadataRetriever().use { it.setDataSource(file.absolutePath); it.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toInt() }
        }.getOrNull() ?: 0
    }

    /**
     * Texture coordinates for the 4 corners of the output square (bottom-left, bottom-right, top-left, top-right),
     * so that the picture comes out upright ([rotation] clockwise, as the file says) and centre-cropped.
     */
    fun cropCoords(width: Int, height: Int, rotation: Int): FloatArray {
        val turned = rotation % 180 != 0
        val dw = if (turned) height else width
        val dh = if (turned) width else height
        val s = min(dw, dh).toFloat()
        val mx = (1f - s / dw) / 2f
        val my = (1f - s / dh) / 2f
        // Corners in "upright picture" coordinates (0..1, origin bottom-left).
        val corners = floatArrayOf(mx, my, 1 - mx, my, mx, 1 - my, 1 - mx, 1 - my)
        val out = FloatArray(8)
        for (k in 0 until 4) {
            val x = corners[k * 2]
            val y = corners[k * 2 + 1]
            // Back from the upright picture to the stored frame: undo the clockwise rotation.
            val (u, v) = when ((rotation % 360 + 360) % 360) {
                90 -> (1 - y) to x
                180 -> (1 - x) to (1 - y)
                270 -> y to (1 - x)
                else -> x to y
            }
            out[k * 2] = u
            out[k * 2 + 1] = v
        }
        return out
    }

    /** EGL on the encoder's input surface, and an external texture that receives the decoded frames. */
    private class Gl(encoderSurface: Surface) {
        private val display: EGLDisplay = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
        private val context: EGLContext
        private val surface: EGLSurface
        private val texture: Int
        private val program: Int
        private val texture2: SurfaceTexture
        val decoderSurface: Surface
        private val thread = HandlerThread("square-frames").apply { start() }
        private val lock = Object()
        private var frameReady = false
        private val stMatrix = FloatArray(16)

        init {
            val v = IntArray(2)
            EGL14.eglInitialize(display, v, 0, v, 1)
            val attribs = intArrayOf(
                EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8,
                EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT, EGL_RECORDABLE_ANDROID, 1, EGL14.EGL_NONE)
            val configs = arrayOfNulls<EGLConfig>(1)
            val n = IntArray(1)
            EGL14.eglChooseConfig(display, attribs, 0, configs, 0, 1, n, 0)
            context = EGL14.eglCreateContext(display, configs[0], EGL14.EGL_NO_CONTEXT,
                intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE), 0)
            surface = EGL14.eglCreateWindowSurface(display, configs[0], encoderSurface, intArrayOf(EGL14.EGL_NONE), 0)
            EGL14.eglMakeCurrent(display, surface, surface, context)

            val ids = IntArray(1)
            GLES20.glGenTextures(1, ids, 0)
            texture = ids[0]
            GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, texture)
            GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
            GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
            GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
            GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
            texture2 = SurfaceTexture(texture)
            texture2.setOnFrameAvailableListener({ synchronized(lock) { frameReady = true; lock.notifyAll() } }, Handler(thread.looper))
            decoderSurface = Surface(texture2)
            program = link(VERTEX, FRAGMENT)
        }

        fun awaitFrame() {
            synchronized(lock) {
                val until = System.currentTimeMillis() + 2500
                while (!frameReady) {
                    val left = until - System.currentTimeMillis()
                    if (left <= 0) throw IllegalStateException("frame timeout")
                    lock.wait(left)
                }
                frameReady = false
            }
            texture2.updateTexImage()
        }

        fun draw(side: Int, tex: FloatArray) {
            texture2.getTransformMatrix(stMatrix)
            GLES20.glViewport(0, 0, side, side)
            GLES20.glClearColor(1f, 1f, 1f, 1f)
            GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)
            GLES20.glUseProgram(program)
            val pos = GLES20.glGetAttribLocation(program, "aPos")
            val tc = GLES20.glGetAttribLocation(program, "aTex")
            GLES20.glEnableVertexAttribArray(pos)
            GLES20.glVertexAttribPointer(pos, 2, GLES20.GL_FLOAT, false, 0, floats(QUAD))
            GLES20.glEnableVertexAttribArray(tc)
            GLES20.glVertexAttribPointer(tc, 2, GLES20.GL_FLOAT, false, 0, floats(tex))
            GLES20.glUniformMatrix4fv(GLES20.glGetUniformLocation(program, "uSt"), 1, false, stMatrix, 0)
            GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
            GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, texture)
            GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
        }

        fun swap(nanos: Long) {
            EGLExt.eglPresentationTimeANDROID(display, surface, nanos)
            EGL14.eglSwapBuffers(display, surface)
        }

        fun release() {
            decoderSurface.release()
            texture2.release()
            EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
            EGL14.eglDestroySurface(display, surface)
            EGL14.eglDestroyContext(display, context)
            EGL14.eglTerminate(display)
            thread.quitSafely()
        }

        private fun floats(a: FloatArray): FloatBuffer =
            ByteBuffer.allocateDirect(a.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer().apply { put(a); position(0) }

        private fun link(vs: String, fs: String): Int {
            fun shader(type: Int, src: String) = GLES20.glCreateShader(type).also { GLES20.glShaderSource(it, src); GLES20.glCompileShader(it) }
            return GLES20.glCreateProgram().also {
                GLES20.glAttachShader(it, shader(GLES20.GL_VERTEX_SHADER, vs))
                GLES20.glAttachShader(it, shader(GLES20.GL_FRAGMENT_SHADER, fs))
                GLES20.glLinkProgram(it)
            }
        }

        companion object {
            const val EGL_RECORDABLE_ANDROID = 0x3142
            /** Bottom-left, bottom-right, top-left, top-right. */
            val QUAD = floatArrayOf(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f)
            const val VERTEX = """
                attribute vec4 aPos;
                attribute vec4 aTex;
                uniform mat4 uSt;
                varying vec2 vTex;
                void main() { gl_Position = aPos; vTex = (uSt * aTex).xy; }"""
            const val FRAGMENT = """
                #extension GL_OES_EGL_image_external : require
                precision mediump float;
                varying vec2 vTex;
                uniform samplerExternalOES sTex;
                void main() { gl_FragColor = texture2D(sTex, vTex); }"""
        }
    }
}
