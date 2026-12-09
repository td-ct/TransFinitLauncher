package app.olauncher.helper

import android.graphics.Color
import app.olauncher.R
import app.olauncher.data.Constants
import org.junit.Assert.assertEquals
import org.junit.Test

class WallpaperFrameTest {

    @Test
    fun knownColorsKeepTheirLabel() {
        assertEquals(R.string.wallpaper_frame_auto, wallpaperFrame(Constants.WALLPAPER_FRAME_AUTO).label)
        assertEquals(R.string.wallpaper_frame_black, wallpaperFrame(Color.BLACK).label)
        assertEquals(R.string.wallpaper_frame_white, wallpaperFrame(Color.WHITE).label)
    }

    @Test
    fun unknownColorsFallBackToAutomatic() {
        val frame = wallpaperFrame(Color.MAGENTA)

        assertEquals(Constants.WALLPAPER_FRAME_AUTO, frame.color)
        assertEquals(R.string.wallpaper_frame_auto, frame.label)
    }

    @Test
    fun thePaletteStartsWithAutomatic() {
        assertEquals(Constants.WALLPAPER_FRAME_AUTO, wallpaperFrames.first().color)
    }
}
