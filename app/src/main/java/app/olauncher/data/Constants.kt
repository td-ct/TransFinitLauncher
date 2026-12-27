package app.olauncher.data

object Constants {

    object Key {
        const val FLAG = "flag"
        const val RENAME = "rename"
        const val GROUP_SLOT = "groupSlot"
        const val GROUP_PATH = "groupPath"
    }

    object Dialog {
        const val ABOUT = "ABOUT"
        const val WALLPAPER = "WALLPAPER"
        const val REVIEW = "REVIEW"
        const val RATE = "RATE"
        const val SHARE = "SHARE"
        const val HIDDEN = "HIDDEN"
        const val KEYBOARD = "KEYBOARD"
        const val DIGITAL_WELLBEING = "DIGITAL_WELLBEING"
    }

    object UserState {
        const val START = "START"
        const val WALLPAPER = "WALLPAPER"
        const val REVIEW = "REVIEW"
        const val RATE = "RATE"
        const val SHARE = "SHARE"
    }

    object DateTime {
        const val OFF = 0
        const val ON = 1
        const val DATE_ONLY = 2

        fun isTimeVisible(dateTimeVisibility: Int): Boolean {
            return dateTimeVisibility == ON
        }

        fun isDateVisible(dateTimeVisibility: Int): Boolean {
            return dateTimeVisibility == ON || dateTimeVisibility == DATE_ONLY
        }
    }

    object CharacterIndicator {
        const val SHOW = 102
        const val HIDE = 101
    }

    val CLOCK_APP_PACKAGES = arrayOf(
        "com.google.android.deskclock", //Google Clock
        "com.sec.android.app.clockpackage", //Samsung Clock
        "com.oneplus.deskclock", //OnePlus Clock
        "com.miui.clock", //Xiaomi Clock
    )

    const val WALL_TYPE_LIGHT = "light"
    const val WALL_TYPE_DARK = "dark"

    const val WALLPAPER_SOURCE_LEGACY_OLAUNCHER = "default"
    const val WALLPAPER_SOURCE_NONE = "none"
    const val WALLPAPER_SOURCE_SYSTEM = "system"
    const val WALLPAPER_SOURCE_OPENVERSE = "openverse"
    const val WALLPAPER_SOURCE_MET = "met"
    const val WALLPAPER_SOURCE_COLOR = "color"
    const val WALLPAPER_SOURCE_CUSTOM = "custom"
    const val WALLPAPER_BRIGHTNESS_ANY = "any"
    const val WALLPAPER_BRIGHTNESS_LIGHT = "light"
    const val WALLPAPER_BRIGHTNESS_DARK = "dark"

    val WALLPAPER_INTERVALS_MINUTES = listOf(0, 5, 15, 30, 60, 180, 360, 720, 1440)
    const val DEFAULT_WALLPAPER_INTERVAL_MINUTES = 240
    const val MIN_PERIODIC_WALLPAPER_MINUTES = 15
    const val WALLPAPER_FRAME_AUTO = 0
    const val TEXT_COLOR_AUTO = 0
    const val TEXT_OUTLINE_OFF = 0

//    const val THEME_MODE_DARK = 0
//    const val THEME_MODE_LIGHT = 1
//    const val THEME_MODE_SYSTEM = 2

    const val FLAG_LAUNCH_APP = 100
    const val FLAG_HIDDEN_APPS = 101

    const val HOME_SLOT_COUNT = 8
    const val MAX_HOME_SLOTS = 256

    const val SORT_ALPHABETICAL = 0
    const val SORT_USAGE = 1

    const val FLAG_SET_HOME_APP_1 = 1
    const val FLAG_SET_HOME_APP_2 = 2
    const val FLAG_SET_HOME_APP_3 = 3
    const val FLAG_SET_HOME_APP_4 = 4
    const val FLAG_SET_HOME_APP_5 = 5
    const val FLAG_SET_HOME_APP_6 = 6
    const val FLAG_SET_HOME_APP_7 = 7
    const val FLAG_SET_HOME_APP_8 = 8
    const val FLAG_SET_HOME_APP_BASE = 1000

    fun homeAppFlag(slot: Int): Int = FLAG_SET_HOME_APP_BASE + slot

    const val FLAG_SET_SWIPE_LEFT_APP = 11
    const val FLAG_SET_SWIPE_RIGHT_APP = 12
    const val FLAG_SET_CLOCK_APP = 13
    const val FLAG_SET_CALENDAR_APP = 14
    const val FLAG_SET_SCREEN_TIME_APP = 15

    const val REQUEST_CODE_ENABLE_ADMIN = 666
    const val REQUEST_CODE_LAUNCHER_SELECTOR = 678

    const val HINT_RATE_US = 15

    const val LONG_PRESS_DELAY_MS = 500L
    const val ONE_DAY_IN_MILLIS = 86400000L
    const val ONE_HOUR_IN_MILLIS = 3600000L
    const val ONE_MINUTE_IN_MILLIS = 60000L

    const val MIN_ANIM_REFRESH_RATE = 30f

    const val URL_ABOUT_OLAUNCHER = "https://tanujnotes.substack.com/p/olauncher-minimal-af-launcher?utm_source=olauncher"
    const val URL_OLAUNCHER_PRIVACY = "https://tanujnotes.notion.site/Olauncher-Privacy-Policy-dd6ac5101ddd4b3da9d27057889d44ab"
    const val URL_OLAUNCHER_GITHUB = "https://www.github.com/tanujnotes/Olauncher"
    const val URL_PIXCAELIUM = "https://pixcaelium.de"
    const val URL_GPL3 = "https://www.gnu.org/licenses/gpl-3.0.html"
    const val URL_OLAUNCHER_README = "https://github.com/tanujnotes/Olauncher#readme"
    const val URL_PLAY_DATA_SAFETY =
        "https://support.google.com/googleplay/android-developer/answer/10787469"
    const val URL_OLAUNCHER_PLAY_STORE = "https://play.google.com/store/apps/details?id=app.olauncher"
    const val URL_PLAY_STORE_DEV = "https://play.google.com/store/apps/dev?id=7198807840081074933"
    const val URL_TWITTER_TANUJ = "https://x.com/tanujnotes"
    const val URL_TANUJ_SITE = "https://tanujnotes.github.io"
    const val URL_TANUJ_COFFEE = "https://buymeacoffee.com/tanujnote"
    const val URL_OPENVERSE_IMAGES = "https://api.openverse.org/v1/images/"
    const val URL_MET_SEARCH = "https://collectionapi.metmuseum.org/public/collection/v1.1/search"
    const val URL_MET_OBJECT = "https://collectionapi.metmuseum.org/public/collection/v1/objects/"
    const val URL_DUCK_SEARCH = "https://duck.co/?q="

    const val ALARM_SOURCE_NAHSH = "nahsh"
    const val ALARM_SOURCE_GTFSDE = "gtfsde"
    const val ALARM_SOURCE_DELFI = "delfi"
    const val ALARM_SOURCE_KVG = "kvg"
    const val ALARM_SOURCE_VBB = "vbb"
    const val ALARM_VBB_BASE = "https://v6.vbb.transport.rest"
    const val ALARM_PROXY_BASE = "https://pixcaelium.timo-damm.de/apps/citysurfers"
    const val ALARM_URL_NAHSH = "$ALARM_PROXY_BASE/delfiproxy.php"
    const val ALARM_URL_GTFSDE = "$ALARM_PROXY_BASE/gtfsproxy.php"
    const val ALARM_BOARD_URL = "$ALARM_PROXY_BASE/delfirouting.php"
    const val ALARM_KVG_BASE = "https://kvg-internetservice-proxy.p.networkteam.com/internetservice"
    const val ALARM_STOPS_BBOX = "top=324000000&bottom=-324000000&left=-648000000&right=648000000"
    const val ALARM_STOPS_URL = "$ALARM_KVG_BASE/geoserviceDispatcher/services/stopinfo/stops?$ALARM_STOPS_BBOX"
    const val ALARM_STOPPOINTS_URL = "$ALARM_KVG_BASE/geoserviceDispatcher/services/stopinfo/stopPoints?$ALARM_STOPS_BBOX"
    const val ALARM_PASSAGES_URL = "$ALARM_KVG_BASE/services/passageInfo/stopPassages/stop"
    const val ALARM_STOPPOINT_PASSAGES_URL = "$ALARM_KVG_BASE/services/passageInfo/stopPassages/stopPoint"
    const val ALARM_TRIP_PASSAGES_URL = "$ALARM_KVG_BASE/services/tripInfo/tripPassages"
    const val ALARM_HAFAS_GATE = "https://nahsh.hafas.cloud/gate"
    const val ALARM_DEFAULT_HORIZON_MINUTES = 60
    const val ALARM_HOME_COUNTDOWN_MINUTES = 15
    const val ALARM_LAMP_COLOR_INTERVAL_MS = 2_000L
    const val ALARM_ON_TIME_SECONDS = 60
    const val ALARM_MINOR_DELAY_SECONDS = 300
    const val ALARM_LIST_GRACE_MINUTES = 30
    const val URL_DIGITAL_WELLBEING_LEARN_MORE = "https://tanujnotes.substack.com/p/digital-wellbeing-app-on-android?utm_source=olauncher"

    const val DIGITAL_WELLBEING_PACKAGE_NAME = "com.google.android.apps.wellbeing"
    const val DIGITAL_WELLBEING_ACTIVITY = "com.google.android.apps.wellbeing.settings.TopLevelSettingsActivity"
    const val DIGITAL_WELLBEING_SAMSUNG_PACKAGE_NAME = "com.samsung.android.forest"
    const val DIGITAL_WELLBEING_SAMSUNG_ACTIVITY = "com.samsung.android.forest.launcher.LauncherActivity"
    const val WALLPAPER_WORKER_NAME = "WALLPAPER_WORKER_NAME"

    internal fun normalizeWallpaperSource(source: String): String = when (source) {
        WALLPAPER_SOURCE_LEGACY_OLAUNCHER -> WALLPAPER_SOURCE_OPENVERSE
        WALLPAPER_SOURCE_NONE -> WALLPAPER_SOURCE_SYSTEM
        else -> source
    }

    internal fun migratedWallpaperIntervalMinutes(
        storedMinutes: Int,
        storedHours: Int,
        dailyWallpaper: Boolean,
    ): Int = when {
        storedMinutes == 0 -> 0
        storedMinutes > 0 -> if (dailyWallpaper) storedMinutes else 0
        dailyWallpaper -> storedHours.coerceAtLeast(1) * 60
        else -> 0
    }

    internal fun automaticWallpaperEnabled(source: String, intervalMinutes: Int): Boolean =
        intervalMinutes > 0 &&
            (source == WALLPAPER_SOURCE_OPENVERSE || source == WALLPAPER_SOURCE_MET)
}
