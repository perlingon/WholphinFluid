package com.github.damontecres.wholphin.services

import android.content.Context
import com.github.damontecres.wholphin.data.model.BaseItem
import timber.log.Timber
import java.io.File
import java.time.LocalDateTime

/**
 * Files for looking back over weeks at how the home page's first row works out (logcat doesn't
 * keep that long), in the app's external files folder, which app updates keep:
 * - current_row_history.csv: one line per different row (see [CurrentRow.SUMMARY_HEADER])
 * - current_row_clicks.csv: one line per card clicked or played from the row
 *
 * Get them with: adb pull /sdcard/Android/data/<package>/files/current_row_history.csv
 */
object CurrentRowHistory {
    private const val ROWS_FILE = "current_row_history.csv"
    private const val CLICKS_FILE = "current_row_clicks.csv"
    private const val CLICKS_HEADER = "time;position;note;type;action"

    // Newest lines kept in each file
    private const val MAX_LINES = 5000

    /** Saves the row's summary, unless the last row saved was the same */
    @Synchronized
    fun saveRow(
        context: Context,
        summary: String,
        now: LocalDateTime = LocalDateTime.now(),
    ) {
        append(context, ROWS_FILE, CurrentRow.SUMMARY_HEADER, summary, now, skipIfSame = true)
    }

    /** Saves a click on (or play from) the card at [position] in the row */
    @Synchronized
    fun saveClick(
        context: Context,
        item: BaseItem,
        position: Int,
        played: Boolean,
        now: LocalDateTime = LocalDateTime.now(),
    ) {
        val note = item.cardNote?.let { runCatching { context.resources.getResourceEntryName(it) }.getOrNull() } ?: "-"
        val line = listOf(position + 1, note, item.type.name, if (played) "play" else "open").joinToString(";")
        append(context, CLICKS_FILE, CLICKS_HEADER, line, now, skipIfSame = false)
    }

    private fun append(
        context: Context,
        name: String,
        header: String,
        line: String,
        now: LocalDateTime,
        skipIfSame: Boolean,
    ) {
        try {
            val file = File(context.getExternalFilesDir(null) ?: context.filesDir, name)
            val lines = if (file.exists()) file.readLines().filter { it.isNotBlank() } else listOf(header)
            if (skipIfSame && lines.lastOrNull()?.substringAfter(';') == line) return
            val kept = listOf(lines.first()) + lines.drop(1).takeLast(MAX_LINES - 1) + "${now.withNano(0)};$line"
            file.writeText(kept.joinToString("\n", postfix = "\n"))
        } catch (ex: Exception) {
            Timber.w(ex, "Current row: could not save to %s", name)
        }
    }
}
