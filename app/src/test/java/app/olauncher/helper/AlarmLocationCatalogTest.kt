package app.olauncher.helper

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AlarmLocationCatalogTest {

    private fun entry(postalCode: String, lat: String, lon: String): AlarmLocationEntry {
        return parseAlarmLocationEntry("$postalCode\t$lat\t$lon")!!
    }

    @Test
    fun exactPostalCodesResolveOffline() {
        val entries = listOf(
            entry("24143", "54.30610", "10.14480"),
            entry("20095", "53.54942", "10.00585"),
        )

        val kiel = resolveAlarmLocation(entries, "24143")!!
        val hamburg = resolveAlarmLocation(entries, " 20095 ")!!

        assertEquals(54.30610, kiel.first, 0.0)
        assertEquals(10.14480, kiel.second, 0.0)
        assertEquals(53.54942, hamburg.first, 0.0)
        assertEquals(10.00585, hamburg.second, 0.0)
    }

    @Test
    fun cityNamesAndInvalidPostalCodesStayUnprioritized() {
        val entries = listOf(entry("24103", "54.3205", "10.1327"))

        assertNull(resolveAlarmLocation(entries, "Kiel"))
        assertNull(resolveAlarmLocation(entries, "24103 Kiel"))
        assertNull(resolveAlarmLocation(entries, "2410"))
        assertNull(resolveAlarmLocation(entries, "241033"))
        assertNull(resolveAlarmLocation(entries, "99999"))
        assertNull(resolveAlarmLocation(entries, ""))
        assertNull(parseAlarmLocationEntry("DE\t24103\tKiel\t54.3205\t10.1327"))
    }

    @Test
    fun prioritySortsAllResultsWithoutFiltering() {
        val kiel = DepartureAlarmClient.StopInfo("kiel", "Kiel Hbf", 54.3142, 10.1314)
        val hamburg = DepartureAlarmClient.StopInfo("hamburg", "Hamburg Hbf", 53.5529, 10.0072)
        val berlin = DepartureAlarmClient.StopInfo("berlin", "Berlin Hbf", 52.525, 13.3694)
        val stops = listOf(berlin, hamburg, kiel)

        val prioritized = DepartureAlarmClient.prioritizeStops(stops, 54.3061 to 10.1448)

        assertEquals(listOf("kiel", "hamburg", "berlin"), prioritized.map { it.id })
        assertEquals(3, prioritized.size)
        assertEquals(stops, DepartureAlarmClient.prioritizeStops(stops, null))
    }
}
