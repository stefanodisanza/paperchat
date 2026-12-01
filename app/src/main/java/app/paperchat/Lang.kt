package app.paperchat

import android.content.Context
import android.content.res.Configuration
import java.util.Locale

/**
 * Language: the phone's (default), or Italian / English chosen in Settings.
 * Applied to the activity and to the app context (notifications, message placeholders).
 */
object Lang {
    const val AUTO = ""
    val choices = listOf(AUTO, "it", "en")

    fun get(context: Context): String =
        context.getSharedPreferences("settings", Context.MODE_PRIVATE).getString("lang", AUTO) ?: AUTO

    fun set(context: Context, lang: String) {
        context.getSharedPreferences("settings", Context.MODE_PRIVATE).edit().putString("lang", lang).apply()
        applyToApp(context.applicationContext)
    }

    /** Context with the chosen language (unchanged when it follows the phone). */
    fun wrap(base: Context): Context {
        val lang = get(base)
        if (lang == AUTO) return base
        val config = Configuration(base.resources.configuration).apply { setLocale(Locale(lang)) }
        return base.createConfigurationContext(config)
    }

    /** Updates the app-wide resources too, so texts made outside the screens follow the choice. */
    @Suppress("DEPRECATION")
    fun applyToApp(app: Context) {
        val lang = get(app)
        val locale = if (lang == AUTO) android.content.res.Resources.getSystem().configuration.locales[0] else Locale(lang)
        val config = Configuration(app.resources.configuration).apply { setLocale(locale) }
        app.resources.updateConfiguration(config, app.resources.displayMetrics)
        Locale.setDefault(locale)
    }
}
