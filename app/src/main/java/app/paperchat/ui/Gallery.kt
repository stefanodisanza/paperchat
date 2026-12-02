package app.paperchat.ui

import android.content.ContentValues
import android.content.Context
import android.os.Environment
import android.provider.MediaStore
import android.webkit.MimeTypeMap
import java.io.File
import java.util.Locale

/**
 * Saves a received file where the phone's Gallery and Files apps find it, as Telegram's "Salva nella galleria":
 * photos in Pictures/PaperChat, videos in Movies/PaperChat, anything else in Download/PaperChat.
 * MediaStore needs no permission from Android 10 on.
 */
object Gallery {
    const val FOLDER = "PaperChat"

    enum class Kind { IMAGE, VIDEO, FILE }

    /** "PaperChat_20261202_153012.jpg", as cameras name their pictures. */
    fun newName(ext: String): String =
        "PaperChat_" + java.text.SimpleDateFormat("yyyyMMdd_HHmmss", Locale.ROOT).format(java.util.Date()) + "." + ext

    fun mime(name: String): String {
        val ext = name.substringAfterLast('.', "").lowercase(Locale.ROOT)
        return MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: when (ext) {
            "jpg", "jpeg" -> "image/jpeg"
            "png" -> "image/png"
            "webp" -> "image/webp"
            "mp4" -> "video/mp4"
            else -> "application/octet-stream"
        }
    }

    fun kind(mime: String) = when {
        mime.startsWith("image/") -> Kind.IMAGE
        mime.startsWith("video/") -> Kind.VIDEO
        else -> Kind.FILE
    }

    /** Copies [path] to shared storage under [name] (the file's own name when blank). Returns the kind saved. */
    fun save(context: Context, path: String, name: String = ""): Kind {
        val src = File(path)
        val display = name.ifBlank { src.name }.let { if ('.' in it) it else it + "." + (src.extension.ifEmpty { "bin" }) }
        val type = mime(display).let { if (it == "application/octet-stream") mime(src.name) else it }
        val kind = kind(type)
        val (collection, dir) = when (kind) {
            Kind.IMAGE -> MediaStore.Images.Media.EXTERNAL_CONTENT_URI to Environment.DIRECTORY_PICTURES
            Kind.VIDEO -> MediaStore.Video.Media.EXTERNAL_CONTENT_URI to Environment.DIRECTORY_MOVIES
            Kind.FILE -> MediaStore.Downloads.EXTERNAL_CONTENT_URI to Environment.DIRECTORY_DOWNLOADS
        }
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, display)
            put(MediaStore.MediaColumns.MIME_TYPE, type)
            put(MediaStore.MediaColumns.RELATIVE_PATH, "$dir/$FOLDER")
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val resolver = context.contentResolver
        val uri = resolver.insert(collection, values) ?: error("MediaStore refused")
        try {
            resolver.openOutputStream(uri)!!.use { out -> src.inputStream().use { it.copyTo(out) } }
            resolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
        } catch (e: Exception) {
            resolver.delete(uri, null, null)
            throw e
        }
        return kind
    }
}
