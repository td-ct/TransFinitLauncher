package app.olauncher.helper

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsBackupTest {

    @Test
    fun allTypesSurviveTheRoundTrip() {
        val entries = mapOf(
            "HOME_GROUPS" to """{"1":{"type":"group","label":"Mail","children":[]}}""",
            "HOME_TILES" to """{"9":{"type":"app","label":"Mail","package":"com.mail","activity":"","user":"UserHandle{0}"}}""",
            "TEXT_COLOR" to 6,
            "FIRST_OPEN_TIME" to 1_700_000_000_000L,
            "TEXT_SIZE_SCALE" to 1.2f,
            "DAILY_WALLPAPER" to true,
            "HIDDEN_APPS" to setOf("com.a", "com.b"),
        )

        val decoded = SettingsBackup.decode(SettingsBackup.encode(entries))!!

        assertEquals(entries, decoded)
    }

    @Test
    fun theEncodingIsJsonWithAVersion() {
        val json = SettingsBackup.encode(mapOf("KEY" to "value"))

        assertTrue(json.contains("\"version\":${SettingsBackup.VERSION}"))
        assertTrue(json.contains("\"entries\""))
        assertTrue(json.contains("\"KEY\""))
    }

    @Test
    fun unsupportedValuesAreDropped() {
        val decoded = SettingsBackup.decode(
            SettingsBackup.encode(mapOf("GOOD" to 3, "BAD" to listOf("x")))
        )!!

        assertEquals(mapOf("GOOD" to 3), decoded)
    }

    @Test
    fun brokenInputIsRejected() {
        assertNull(SettingsBackup.decode(""))
        assertNull(SettingsBackup.decode("not json"))
        assertNull(SettingsBackup.decode("{}"))
        assertNull(SettingsBackup.decode("""{"version":1}"""))
    }

    @Test
    fun anEmptyBackupIsValid() {
        assertEquals(emptyMap<String, Any?>(), SettingsBackup.decode(SettingsBackup.encode(emptyMap())))
    }

    @Test
    fun alarmAndGroupPayloadsSurviveTheRoundTrip() {
        val alarms = listOf(
            app.olauncher.data.WatchedDeparture(
                id = "1",
                source = app.olauncher.data.Constants.ALARM_SOURCE_KVG,
                stopName = "An der Au",
                stopId = "de:01002:48969::1",
                lat = 54.35518,
                lon = 10.07141,
                line = "22",
                direction = "Kiel Rungholtplatz",
                plannedTime = "08:11",
                days = setOf(2, 3, 4, 5, 6),
                trainNumber = "000104",
                routeNumber = "027",
            )
        )
        val entries = mapOf(
            "DEPARTURE_ALARMS" to app.olauncher.data.DepartureAlarmCodec.encode(alarms),
            "HOME_GROUPS" to """{"1":{"type":"group","label":"Mail","children":[]}}""",
        )
        val decoded = SettingsBackup.decode(SettingsBackup.encode(entries))!!
        assertEquals(alarms, app.olauncher.data.DepartureAlarmCodec.decode(decoded["DEPARTURE_ALARMS"] as String))
        assertTrue((decoded["HOME_GROUPS"] as String).contains("Mail"))
    }

    @Test
    fun brokenEntriesAreSkippedNotFatal() {
        val mixed = SettingsBackup.decode(
            """{"version":1,"entries":{"GOOD":{"t":"s","v":"yes"},"BAD":{"t":"x","v":1}}}"""
        )
        assertEquals(mapOf("GOOD" to "yes"), mixed)
    }
}
