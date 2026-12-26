package app.olauncher.ui

import android.view.Gravity
import org.junit.Assert.assertEquals
import org.junit.Test

class HomeAlarmLayoutTest {

    @Test
    fun countdownAlignmentIsOppositeToMenuAlignment() {
        assertEquals(Gravity.START, oppositeHomeAlignment(Gravity.END))
        assertEquals(Gravity.END, oppositeHomeAlignment(Gravity.START))
        assertEquals(Gravity.CENTER_HORIZONTAL, oppositeHomeAlignment(Gravity.CENTER))
    }

    @Test
    fun countdownRowsCenterOnMenuAndDoNotOverlap() {
        assertEquals(40, alignedAlarmCountdownTop(100, 120, null, 8))
        assertEquals(180, alignedAlarmCountdownTop(240, 120, 160, 8))
        assertEquals(168, alignedAlarmCountdownTop(140, 120, 160, 8))
    }
}
