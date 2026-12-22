package app.olauncher.helper

import android.graphics.Color
import app.olauncher.data.AlarmStatus
import app.olauncher.data.Constants
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DepartureAlarmDialogsTest {

    private fun passage(line: String, time: String, direction: String) =
        DepartureAlarmClient.Passage(line = line, direction = direction, time = time)

    @Test
    fun timesUseOnlySelectedLineAndDirection() {
        val passages = listOf(
            passage("N22", "00:27", "Kiel Rungholtplatz"),
            passage("N22", "23:40", "Klausdorf Ritzebeker Weg"),
            passage("22", "18:31", "Kiel Rungholtplatz"),
            passage("N22", "01:27", "Kiel Rungholtplatz"),
        )

        val times = passageTimesForDay(passages, "N22", "Kiel Rungholtplatz")

        assertEquals(listOf("00:27", "01:27"), times)
    }

    @Test
    fun missingDirectionDoesNotFallBackToAnotherDirection() {
        val passages = listOf(passage("N22", "23:40", "Klausdorf Ritzebeker Weg"))

        assertTrue(passageTimesForDay(passages, "N22", "Kiel Rungholtplatz").isEmpty())
    }

    @Test
    fun incompleteSelectionDoesNotInventTimes() {
        val passages = listOf(passage("N22", "00:27", "Kiel Rungholtplatz"))

        assertTrue(passageTimesForDay(passages, "", "Kiel Rungholtplatz").isEmpty())
        assertTrue(passageTimesForDay(passages, "N22", "").isEmpty())
    }

    @Test
    fun editedTextClearsOnlyADifferentStopSelection() {
        assertFalse(stopSelectionNeedsClear("Kiel Rungholtplatz", " Kiel Rungholtplatz "))
        assertFalse(stopSelectionNeedsClear("Kiel Rungholtplatz", "kiel rungholtplatz"))
        assertFalse(stopSelectionNeedsClear(null, "Kiel An der Au"))

        assertTrue(stopSelectionNeedsClear("Kiel Rungholtplatz", "Kiel An der Au"))
        assertTrue(stopSelectionNeedsClear("Kiel Rungholtplatz", ""))
    }

    @Test
    fun catalogRetriesOnlyOneNetworkFailure() {
        assertTrue(shouldRetryCatalogRequest(0, "HTTP 502"))
        assertFalse(shouldRetryCatalogRequest(1, "HTTP 502"))
        assertFalse(shouldRetryCatalogRequest(0, null))
        assertFalse(shouldRetryCatalogRequest(0, ""))
    }

    @Test
    fun entryColorsAreBlackOutsideWindowAndStatusColoredInside() {
        assertEquals(Color.BLACK, colorForAlarmEntry(AlarmStatus.ON_TIME, false))
        assertEquals(Color.BLACK, colorForAlarmEntry(AlarmStatus.NONE, true))
        assertEquals(Color.GREEN, colorForAlarmEntry(AlarmStatus.ON_TIME, true))
        assertEquals(0xFFFFC107.toInt(), colorForAlarmEntry(AlarmStatus.MINOR, true))
        assertEquals(Color.RED, colorForAlarmEntry(AlarmStatus.SEVERE, true))
    }

    @Test
    fun sourceOptionsPutRegionalProviderThenDelfiGtfsAndNahsh() {
        assertEquals(
            listOf(
                Constants.ALARM_SOURCE_KVG,
                Constants.ALARM_SOURCE_DELFI,
                Constants.ALARM_SOURCE_GTFSDE,
                Constants.ALARM_SOURCE_NAHSH,
            ),
            alarmSourceOptions(Constants.ALARM_SOURCE_KVG).map { it.first },
        )
        assertEquals(
            listOf(
                Constants.ALARM_SOURCE_DELFI,
                Constants.ALARM_SOURCE_GTFSDE,
                Constants.ALARM_SOURCE_NAHSH,
            ),
            alarmSourceOptions("").map { it.first },
        )
    }

    @Test
    fun nightSupplementRequiresSelectedNightLineAndCurrentDay() {
        val night = passage("N22", "00:40", "Klausdorf Ritzebeker Weg")
            .copy(afterMidnight = true)
        val day = passage("22", "08:00", "Klausdorf Ritzebeker Weg")

        assertTrue(shouldLoadNightSupplement(listOf(night, day), "N22", false, 2, 2))
        assertFalse(shouldLoadNightSupplement(listOf(night, day), "22", false, 2, 2))
        assertFalse(shouldLoadNightSupplement(listOf(night, day), "N22", true, 2, 2))
        assertFalse(shouldLoadNightSupplement(listOf(night, day), "N22", false, 3, 2))
        assertFalse(shouldLoadNightSupplement(listOf(night, day), "", false, 2, 2))
    }
}
