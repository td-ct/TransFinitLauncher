package app.olauncher.helper

import android.content.Context

internal data class AlarmLocationEntry(
    val postalCode: String,
    val lat: Double,
    val lon: Double,
)

private val alarmPostalCodeRegex = Regex("^\\d{5}$")

internal fun parseAlarmLocationEntry(line: String): AlarmLocationEntry? {
    val fields = line.split('\t')
    if (fields.size != 3) return null
    val postalCode = fields[0].trim()
    if (!alarmPostalCodeRegex.matches(postalCode)) return null
    val lat = fields[1].toDoubleOrNull() ?: return null
    val lon = fields[2].toDoubleOrNull() ?: return null
    if (lat !in -90.0..90.0 || lon !in -180.0..180.0) return null
    return AlarmLocationEntry(postalCode, lat, lon)
}

internal fun resolveAlarmLocation(
    entries: List<AlarmLocationEntry>,
    query: String,
): Pair<Double, Double>? {
    val postalCode = query.trim()
    if (!alarmPostalCodeRegex.matches(postalCode)) return null
    val match = entries.firstOrNull { it.postalCode == postalCode } ?: return null
    return match.lat to match.lon
}

object AlarmLocationCatalog {
    private var entries: List<AlarmLocationEntry>? = null

    @Synchronized
    fun resolve(context: Context, query: String): Pair<Double, Double>? {
        if (query.trim().isEmpty()) return null
        val current = entries ?: load(context).also { entries = it }
        return resolveAlarmLocation(current, query)
    }

    private fun load(context: Context): List<AlarmLocationEntry> = try {
        context.assets.open("geonames/postal-codes.tsv").bufferedReader().useLines { lines ->
            lines.mapNotNull(::parseAlarmLocationEntry).toList()
        }
    } catch (e: Exception) {
        emptyList()
    }
}
