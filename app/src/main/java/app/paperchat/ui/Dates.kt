package app.paperchat.ui

import android.content.Context
import app.paperchat.R
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** Dates as the Kompakt shows them: "35 min", "12:30", "ieri", "sabato", "23 nov", "23/11/25". */
object Dates {
    /** Current time in milliseconds; tests replace it to get stable screenshots. */
    var now: () -> Long = { System.currentTimeMillis() }

    private fun cal(ms: Long) = Calendar.getInstance().apply { timeInMillis = ms }

    private fun dayIndex(c: Calendar) = c.get(Calendar.YEAR) * 400 + c.get(Calendar.DAY_OF_YEAR)

    private fun daysAgo(seconds: Long): Int {
        val then = cal(seconds * 1000)
        val today = cal(now())
        if (then.get(Calendar.YEAR) == today.get(Calendar.YEAR)) {
            return today.get(Calendar.DAY_OF_YEAR) - then.get(Calendar.DAY_OF_YEAR)
        }
        // Across new year: count with whole days.
        val a = cal(seconds * 1000).apply { set(Calendar.HOUR_OF_DAY, 12) }
        val b = cal(now()).apply { set(Calendar.HOUR_OF_DAY, 12) }
        return ((b.timeInMillis - a.timeInMillis) / 86_400_000L).toInt()
    }

    fun time(seconds: Long): String = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(seconds * 1000))

    /** For the chat list. */
    fun short(context: Context, seconds: Long): String {
        if (seconds <= 0) return ""
        val minutes = (now() / 1000 - seconds) / 60
        val days = daysAgo(seconds)
        return when {
            days == 0 && minutes < 1 -> context.getString(R.string.date_now)
            days == 0 && minutes < 60 -> context.getString(R.string.date_minutes, minutes)
            days == 0 -> time(seconds)
            days == 1 -> context.getString(R.string.date_yesterday)
            days in 2..6 -> SimpleDateFormat("EEEE", locale(context)).format(Date(seconds * 1000))
            sameYear(seconds) -> dayMonth(context, seconds)
            else -> SimpleDateFormat("dd/MM/yy", locale(context)).format(Date(seconds * 1000))
        }
    }

    /** For the separators between days in a conversation. */
    fun day(context: Context, seconds: Long): String {
        val days = daysAgo(seconds)
        return when {
            days == 0 -> context.getString(R.string.date_today)
            days == 1 -> context.getString(R.string.date_yesterday)
            sameYear(seconds) -> dayMonth(context, seconds)
            else -> SimpleDateFormat("d MMM yyyy", locale(context)).format(Date(seconds * 1000)).replace(".", "")
        }
    }

    fun sameDay(a: Long, b: Long) = dayIndex(cal(a * 1000)) == dayIndex(cal(b * 1000))

    private fun sameYear(seconds: Long) = cal(seconds * 1000).get(Calendar.YEAR) == cal(now()).get(Calendar.YEAR)

    private fun dayMonth(context: Context, seconds: Long) =
        SimpleDateFormat("d MMM", locale(context)).format(Date(seconds * 1000)).replace(".", "")

    /** The app's language (it can differ from the phone's, see Lang). */
    private fun locale(context: Context): Locale = context.resources.configuration.locales[0]
}
