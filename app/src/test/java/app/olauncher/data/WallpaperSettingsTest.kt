package app.olauncher.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WallpaperSettingsTest {

    @Test
    fun legacySourcesAreMigratedWithoutChangingPublicSources() {
        assertEquals(
            Constants.WALLPAPER_SOURCE_SYSTEM,
            Constants.normalizeWallpaperSource(Constants.WALLPAPER_SOURCE_NONE),
        )
        assertEquals(
            Constants.WALLPAPER_SOURCE_OPENVERSE,
            Constants.normalizeWallpaperSource(Constants.WALLPAPER_SOURCE_LEGACY_OLAUNCHER),
        )
        assertEquals(
            Constants.WALLPAPER_SOURCE_MET,
            Constants.normalizeWallpaperSource(Constants.WALLPAPER_SOURCE_MET),
        )
    }

    @Test
    fun disabledLegacyUpdatesMigrateToOnDemand() {
        assertEquals(0, Constants.migratedWallpaperIntervalMinutes(-1, 4, false))
        assertEquals(0, Constants.migratedWallpaperIntervalMinutes(15, 4, false))
    }

    @Test
    fun enabledLegacyUpdatesKeepTheirInterval() {
        assertEquals(240, Constants.migratedWallpaperIntervalMinutes(-1, 4, true))
        assertEquals(15, Constants.migratedWallpaperIntervalMinutes(15, 4, true))
        assertEquals(60, Constants.migratedWallpaperIntervalMinutes(-1, 0, true))
    }

    @Test
    fun zeroAlwaysRemainsOnDemand() {
        assertEquals(0, Constants.migratedWallpaperIntervalMinutes(0, 4, false))
        assertEquals(0, Constants.migratedWallpaperIntervalMinutes(0, 4, true))
        assertEquals(0, Constants.WALLPAPER_INTERVALS_MINUTES.first())
    }

    @Test
    fun automaticUpdatesRequireAPublicSourceAndPositiveInterval() {
        assertTrue(Constants.automaticWallpaperEnabled(Constants.WALLPAPER_SOURCE_OPENVERSE, 15))
        assertTrue(Constants.automaticWallpaperEnabled(Constants.WALLPAPER_SOURCE_MET, 15))
        assertFalse(Constants.automaticWallpaperEnabled(Constants.WALLPAPER_SOURCE_OPENVERSE, 0))
        assertFalse(Constants.automaticWallpaperEnabled(Constants.WALLPAPER_SOURCE_SYSTEM, 15))
        assertFalse(Constants.automaticWallpaperEnabled(Constants.WALLPAPER_SOURCE_COLOR, 15))
        assertFalse(Constants.automaticWallpaperEnabled(Constants.WALLPAPER_SOURCE_CUSTOM, 15))
    }
}
