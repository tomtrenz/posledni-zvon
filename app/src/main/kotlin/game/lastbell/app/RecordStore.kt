package game.lastbell.app

import android.content.Context
import androidx.core.content.edit
import game.lastbell.ui.Record

/** Best climb per level, on this device only. */
internal class RecordStore(context: Context) {
    private val prefs = context.getSharedPreferences("records", Context.MODE_PRIVATE)

    fun best(levelId: String): Record? {
        val seconds = prefs.getFloat("$levelId.seconds", -1f)
        return if (seconds < 0f) null else Record(seconds, prefs.getInt("$levelId.letters", 0))
    }

    fun offer(levelId: String, run: Record): Record {
        val old = best(levelId) ?: run
        val merged = Record(minOf(old.seconds, run.seconds), maxOf(old.letters, run.letters))
        prefs.edit {
            putFloat("$levelId.seconds", merged.seconds)
            putInt("$levelId.letters", merged.letters)
        }
        return merged
    }
}
