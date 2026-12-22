package app.olauncher.helper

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
}
