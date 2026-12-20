package app.olauncher.helper

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** In-app ring buffer log, exportable from the settings as a text file. */
object AppLog {
    private const val MAX_ENTRIES = 2000
    private val entries = ArrayDeque<String>()
    private val ts = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)

    @Synchronized
    fun log(tag: String, msg: String) {
        entries.addLast("${ts.format(Date())} $tag: $msg")
        while (entries.size > MAX_ENTRIES) entries.removeFirst()
        android.util.Log.d(tag, msg)
    }

    @Synchronized
    fun snapshot(): String = entries.joinToString("\n")
}

/** Pending import uri delivered via Activity-level onActivityResult. */
object ImportPending {
    @Volatile
    var uri: android.net.Uri? = null
}

/** Pending AI result text loaded from a file via Activity-level onActivityResult. */
object AiPending {
    @Volatile
    var text: String? = null
}
