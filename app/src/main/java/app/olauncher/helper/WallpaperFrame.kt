package app.olauncher.helper

import android.content.Context
import android.graphics.Color
import androidx.annotation.StringRes
import app.olauncher.R
import app.olauncher.data.Constants

data class WallpaperFrame(val color: Int, @StringRes val label: Int)

val wallpaperFrames = listOf(
    WallpaperFrame(Constants.WALLPAPER_FRAME_AUTO, R.string.wallpaper_frame_auto),
    WallpaperFrame(Color.BLACK, R.string.wallpaper_frame_black),
    WallpaperFrame(Color.WHITE, R.string.wallpaper_frame_white),
    WallpaperFrame(Color.DKGRAY, R.string.wallpaper_frame_dark_grey),
    WallpaperFrame(Color.LTGRAY, R.string.wallpaper_frame_light_grey),
)

fun wallpaperFrame(color: Int): WallpaperFrame =
    wallpaperFrames.firstOrNull { it.color == color } ?: wallpaperFrames.first()

fun Context.wallpaperFrameColor(frame: Int): Int {
    if (frame != Constants.WALLPAPER_FRAME_AUTO) return frame
    return if (isDarkThemeOn()) Color.BLACK else Color.WHITE
}
