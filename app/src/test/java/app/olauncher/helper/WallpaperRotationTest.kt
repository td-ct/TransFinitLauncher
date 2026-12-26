package app.olauncher.helper

import app.olauncher.data.Constants
import app.olauncher.data.WallpaperInfo
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WallpaperRotationTest {

    private val imageUrl = "https://example.org/current.jpg"
    private val info = WallpaperInfo(title = "Current image", imageUrl = imageUrl)

    @Test
    fun infoIconRequiresPublicDomainSourceAndExactCurrentImage() {
        assertTrue(wallpaperInfoVisible(Constants.WALLPAPER_SOURCE_OPENVERSE, imageUrl, info))
        assertTrue(wallpaperInfoVisible(Constants.WALLPAPER_SOURCE_MET, imageUrl, info))
        assertFalse(wallpaperInfoVisible(Constants.WALLPAPER_SOURCE_OPENVERSE, "https://example.org/old.jpg", info))
        assertFalse(wallpaperInfoVisible(Constants.WALLPAPER_SOURCE_OPENVERSE, imageUrl, null))
        assertFalse(wallpaperInfoVisible(Constants.WALLPAPER_SOURCE_OPENVERSE, "", info))
    }

    @Test
    fun infoIconIsHiddenForNonImageAndNonAppSources() {
        assertFalse(wallpaperInfoVisible(Constants.WALLPAPER_SOURCE_NONE, imageUrl, info))
        assertFalse(wallpaperInfoVisible(Constants.WALLPAPER_SOURCE_COLOR, imageUrl, info))
        assertFalse(wallpaperInfoVisible(Constants.WALLPAPER_SOURCE_CUSTOM, imageUrl, info))
        assertFalse(PublicDomainWallpaper.isPublicDomainSource(Constants.WALLPAPER_SOURCE_NONE))
    }
}
