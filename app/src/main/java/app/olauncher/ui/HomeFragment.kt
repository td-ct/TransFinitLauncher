package app.olauncher.ui

import android.app.admin.DevicePolicyManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.content.pm.LauncherApps
import android.content.pm.ShortcutInfo
import android.net.Uri
import android.provider.Settings
import android.content.res.Configuration
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.Menu
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import android.util.TypedValue
import androidx.annotation.RequiresApi
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.bundleOf
import androidx.core.view.doOnLayout
import androidx.core.view.isVisible
import androidx.core.view.setPadding
import androidx.lifecycle.Observer
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.ViewModelProvider
import androidx.navigation.fragment.findNavController
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import java.util.concurrent.TimeUnit
import app.olauncher.MainViewModel
import app.olauncher.R
import app.olauncher.data.AppModel
import app.olauncher.data.AlarmStatus
import app.olauncher.data.Constants
import app.olauncher.data.HomeAppLocation
import app.olauncher.data.HomeTile
import app.olauncher.data.Prefs
import app.olauncher.data.TileTransferMode
import app.olauncher.data.WatchedDeparture
import app.olauncher.data.activeAlarmStatuses
import app.olauncher.data.alarmColorIndex
import app.olauncher.data.alarmStatusCacheMap
import app.olauncher.data.formatAlarmCountdown
import app.olauncher.data.formatServiceTime
import app.olauncher.data.nextDepartureMillis
import app.olauncher.data.groupAt
import app.olauncher.data.groupDestinations
import app.olauncher.data.firstEmptyHomeSlot
import app.olauncher.data.homePageCount
import app.olauncher.data.homePageForIndex
import app.olauncher.data.homeVisibleSlots
import app.olauncher.data.transferSlotTile
import app.olauncher.data.transferChild
import app.olauncher.data.insertTileAt
import app.olauncher.data.removeTileAt
import app.olauncher.data.removeSlotTile
import app.olauncher.data.appendToGroup
import app.olauncher.data.moveTileTo
import app.olauncher.data.swapTiles
import app.olauncher.data.tileAt
import app.olauncher.data.updateTileAt
import app.olauncher.data.insertAt
import app.olauncher.data.move
import app.olauncher.data.removeAt
import app.olauncher.data.replaceAt
import app.olauncher.data.updateGroupAt
import app.olauncher.databinding.FragmentHomeBinding
import app.olauncher.ui.widget.OutlinedTextView
import app.olauncher.helper.DepartureAlarmClient
import app.olauncher.helper.DepartureAlarmWorker
import app.olauncher.helper.PublicDomainWallpaper
import app.olauncher.helper.appUsagePermissionGranted
import app.olauncher.helper.colorForStatus
import app.olauncher.helper.scheduleNextAlarmRefresh
import app.olauncher.helper.showDepartureAlarmDialog
import app.olauncher.helper.OlDialog
import app.olauncher.helper.createDialog
import app.olauncher.helper.darkOutlineForColor
import app.olauncher.helper.dpToPx
import app.olauncher.helper.expandNotificationDrawer
import app.olauncher.helper.getChangedAppTheme
import app.olauncher.helper.getUserHandleFromString
import app.olauncher.helper.isPackageInstalled
import app.olauncher.helper.openAlarmApp
import app.olauncher.helper.openCalendar
import app.olauncher.helper.openCameraApp
import app.olauncher.helper.openDialerApp
import app.olauncher.helper.openUrl
import app.olauncher.helper.setPlainWallpaperByTheme
import app.olauncher.helper.showGroupNameDialog
import app.olauncher.helper.showPopupMenu
import app.olauncher.helper.uninstall
import app.olauncher.helper.showToast
import app.olauncher.helper.wallpaperInfoVisible
import app.olauncher.helper.applyTextStyle
import app.olauncher.helper.textStyle
import app.olauncher.listener.OnSwipeTouchListener
import app.olauncher.listener.ViewSwipeTouchListener
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private data class HomeAlarmEntry(
    val departure: WatchedDeparture,
    val status: AlarmStatus,
    val remainingMillis: Long,
)

private data class HomeAlarmViews(
    val row: LinearLayout,
    val station: OutlinedTextView,
    val countdown: OutlinedTextView,
)

internal fun oppositeHomeAlignment(homeAlignment: Int): Int =
    when (homeAlignment and Gravity.HORIZONTAL_GRAVITY_MASK) {
        Gravity.START and Gravity.HORIZONTAL_GRAVITY_MASK -> Gravity.END
        Gravity.END and Gravity.HORIZONTAL_GRAVITY_MASK -> Gravity.START
        else -> Gravity.CENTER_HORIZONTAL
    }

internal fun alignedAlarmCountdownTop(
    menuCenterY: Int,
    rowHeight: Int,
    previousBottom: Int?,
    spacing: Int,
): Int {
    val centeredTop = menuCenterY - rowHeight / 2
    return if (previousBottom == null) centeredTop else maxOf(centeredTop, previousBottom + spacing)
}

class HomeFragment : BaseFragment(), View.OnClickListener, View.OnLongClickListener {

    companion object {
        private const val MENU_TILE_APP = 1
        private const val MENU_TILE_MOVE = 2
        private const val MENU_TILE_UNINSTALL = 94
        private const val MENU_TILE_COPY = 92
        private const val MENU_TILE_PASTE = 93
        private const val MENU_TILE_CUT = 95
        private const val MENU_TILE_ADD = 3
        private const val MENU_TILE_DELETE = 4
        private const val MENU_TILE_RENAME = 5
        private const val MENU_TILE_RESET = 6
        private const val MENU_TILE_GROUP = 7
        private const val MENU_TILE_APP_INFO = 8
        private const val MENU_SHORTCUT_BASE = 1000
        private const val WALLPAPER_TICK_MS = 20_000L
    }

    private lateinit var prefs: Prefs
    private lateinit var viewModel: MainViewModel
    private lateinit var deviceManager: DevicePolicyManager

    private var _binding: FragmentHomeBinding? = null
    private val binding get() = _binding!!

    private var openSlot = 0
    private val openPath = mutableListOf<Int>()
    private val groupTileViews = mutableListOf<View>()
    private var wallpaperTicker: Job? = null
    private var alarmTicker: Job? = null
    private var alarmRefreshJob: Job? = null
    private var alarmCountdownKey: String? = null
    private val alarmCountdownViews = mutableListOf<HomeAlarmViews>()
    private var batteryReceiver: BroadcastReceiver? = null
    private var batteryBlinkRunnable: Runnable? = null
    private var exitGroupOnResume = false
    private var wallpaperInfoRequested = false
    private var dragTile: View? = null
    private var dragFromIndex = -1
    private var dragToIndex = -1

    private val backCallback = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() {
            goBackOneLevel()
        }
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentHomeBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        prefs = Prefs(requireContext())
        viewModel = activity?.run {
            ViewModelProvider(this)[MainViewModel::class.java]
        } ?: throw Exception("Invalid Activity")

        deviceManager = context?.getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager

        initObservers()
        setHomeAlignment(prefs.homeAlignment)
        initSwipeTouchListener()
        initClickListeners()
        requireActivity().onBackPressedDispatcher.addCallback(viewLifecycleOwner, backCallback)
    }

    override fun onResume() {
        super.onResume()
        if (exitGroupOnResume) {
            exitGroupOnResume = false
            resetGroupState()
        }
        val location = viewModel.consumeHomeLocation()
        if (location != null) {
            openHomeLocation(location)
        } else {
            viewModel.consumeHomeTile()?.let { (tile, mode) ->
                setPendingClipboard(MoveSource.External, tile, mode)
            }
            populateHomeScreen(false)
        }
        viewModel.isOlauncherDefault()
        startWallpaperTicker()
        requestWallpaperInfoIfMissing()
        updateAlarmLamp()
        updateBatteryLevel()
        if (batteryReceiver == null) {
            batteryReceiver = object : BroadcastReceiver() {
                override fun onReceive(context: Context?, intent: Intent?) {
                    updateBatteryLevel()
                }
            }
            requireContext().registerReceiver(
                batteryReceiver,
                IntentFilter(Intent.ACTION_BATTERY_CHANGED),
            )
        }
        if (prefs.showStatusBar) showStatusBar()
        else hideStatusBar()
    }

    private fun updateAlarmLamp() {
        if (_binding == null) return
        val appContext = requireContext().applicationContext
        binding.alarmLamp?.apply {
            isVisible = true
            setOnClickListener { showDepartureAlarmDialog() }
        }
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()
        WorkManager.getInstance(appContext).enqueueUniquePeriodicWork(
            "departureAlarmRefresh",
            ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<DepartureAlarmWorker>(7, TimeUnit.DAYS)
                .setConstraints(constraints)
                .build(),
        )
        scheduleNextAlarmRefresh(appContext)
        alarmRefreshJob?.cancel()
        alarmTicker?.cancel()
        alarmTicker = null
        if (prefs.getWatchedDepartures().isEmpty()) {
            renderAlarmHome()
            return
        }
        startAlarmTicker()
        alarmRefreshJob = viewLifecycleOwner.lifecycleScope.launch(Dispatchers.IO) {
            DepartureAlarmClient.refreshStatuses(appContext)
            withContext(Dispatchers.Main) { renderAlarmHome() }
        }
    }

    private fun startAlarmTicker() {
        alarmTicker?.cancel()
        alarmTicker = viewLifecycleOwner.lifecycleScope.launch {
            while (isActive) {
                renderAlarmHome()
                delay(1_000L)
            }
        }
    }

    private fun renderAlarmHome() {
        val currentBinding = _binding ?: return
        val now = Calendar.getInstance()
        val watched = prefs.getWatchedDepartures()
        val statuses = alarmStatusCacheMap(prefs.alarmStatusCache)
        val nowDay = now.get(Calendar.DAY_OF_WEEK)
        val nowMinutes = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE)
        val lampColors = activeAlarmStatuses(
            watched,
            statuses,
            nowDay,
            nowMinutes,
            prefs.alarmHorizonMinutes,
        ).map { colorForStatus(it) }
        currentBinding.alarmLamp?.let { lamp ->
            val color = if (lampColors.isEmpty()) {
                colorForStatus(AlarmStatus.NONE)
            } else {
                lampColors[alarmColorIndex(
                    System.currentTimeMillis(),
                    Constants.ALARM_LAMP_COLOR_INTERVAL_MS,
                    lampColors.size,
                )]
            }
            lamp.imageTintList = ColorStateList.valueOf(color)
        }
        currentBinding.dateTimeLayout.isVisible =
            prefs.dateTimeVisibility != Constants.DateTime.OFF || watched.isNotEmpty()
        val countdownLayout = currentBinding.alarmCountdownLayout ?: return
        val entries = watched.mapNotNull { item ->
            val departureMillis = nextDepartureMillis(item, now) ?: return@mapNotNull null
            val remaining = departureMillis - now.timeInMillis
            if (remaining !in 0L..Constants.ALARM_HOME_COUNTDOWN_MINUTES * 60_000L) {
                return@mapNotNull null
            }
            HomeAlarmEntry(item, statuses[item.id] ?: AlarmStatus.NONE, remaining)
        }.sortedBy { it.remainingMillis }
        val key = entries.joinToString("|") { it.departure.id }
        if (entries.isEmpty()) {
            if (alarmCountdownKey != null || alarmCountdownViews.isNotEmpty()) {
                countdownLayout.removeAllViews()
                alarmCountdownViews.clear()
                alarmCountdownKey = null
            }
            countdownLayout.isVisible = false
            return
        }
        countdownLayout.isVisible = true
        val rebuild = key != alarmCountdownKey || alarmCountdownViews.size != entries.size
        val countdownGravity = oppositeHomeAlignment(prefs.homeAlignment)
        if (rebuild) {
            countdownLayout.removeAllViews()
            alarmCountdownViews.clear()
            entries.forEach {
                val station = OutlinedTextView(countdownLayout.context).apply {
                    textSize = 16f
                    setTypeface(typeface, Typeface.BOLD)
                    maxLines = 2
                    setPadding(0, 4.dpToPx(), 0, 0)
                }
                val countdown = OutlinedTextView(countdownLayout.context).apply {
                    textSize = 26f
                    setTypeface(typeface, Typeface.BOLD)
                    maxLines = 1
                    setPadding(0, 0, 0, 8.dpToPx())
                }
                val row = LinearLayout(countdownLayout.context).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = countdownGravity
                    layoutParams = FrameLayout.LayoutParams(
                        FrameLayout.LayoutParams.WRAP_CONTENT,
                        FrameLayout.LayoutParams.WRAP_CONTENT,
                    ).apply {
                        gravity = countdownGravity or Gravity.TOP
                    }
                    setOnClickListener { showDepartureAlarmDialog() }
                    addView(station)
                    addView(countdown)
                }
                countdownLayout.addView(row)
                alarmCountdownViews += HomeAlarmViews(row, station, countdown)
            }
            alarmCountdownKey = key
        }
        entries.forEachIndexed { index, entry ->
            val views = alarmCountdownViews.getOrNull(index) ?: return@forEachIndexed
            val color = colorForStatus(entry.status)
            val density = countdownLayout.resources.displayMetrics.density
            views.station.text = "${entry.departure.stopName} · ${entry.departure.displayLine} ${formatServiceTime(entry.departure.plannedTime)}"
            views.countdown.text = formatAlarmCountdown(entry.remainingMillis)
            views.row.gravity = countdownGravity
            listOf(views.station, views.countdown).forEach { view ->
                view.setTextColor(color)
                view.textOutline = darkOutlineForColor(color, density)
                view.gravity = countdownGravity
            }
        }
        if (rebuild) scheduleAlarmCountdownPosition()
    }

    private fun scheduleAlarmCountdownPosition() {
        val countdownLayout = _binding?.alarmCountdownLayout ?: return
        if (!countdownLayout.isVisible || alarmCountdownViews.isEmpty()) return
        countdownLayout.doOnLayout { positionAlarmCountdowns() }
    }

    private fun positionAlarmCountdowns() {
        val currentBinding = _binding ?: return
        val countdownLayout = currentBinding.alarmCountdownLayout ?: return
        if (!countdownLayout.isVisible) return
        val menuViews = (if (openSlot == 0) homeSlotViews() else groupTileViews)
            .filter { it.visibility == View.VISIBLE }
        val parentLocation = IntArray(2)
        countdownLayout.getLocationOnScreen(parentLocation)
        val dateLocation = IntArray(2)
        currentBinding.dateTimeLayout.getLocationOnScreen(dateLocation)
        val spacing = 8.dpToPx()
        val fallbackTop = dateLocation[1] - parentLocation[1] +
            currentBinding.dateTimeLayout.height + spacing
        var previousBottom: Int? = null
        val countdownGravity = oppositeHomeAlignment(prefs.homeAlignment)
        alarmCountdownViews.forEachIndexed { index, views ->
            val row = views.row
            val rowHeight = row.height.takeIf { it > 0 }
                ?: row.measuredHeight.takeIf { it > 0 }
                ?: run {
                    val width = countdownLayout.width
                    val widthSpec = if (width > 0) {
                        View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.AT_MOST)
                    } else {
                        View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
                    }
                    row.measure(
                        widthSpec,
                        View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
                    )
                    row.measuredHeight
                }
            val menuView = menuViews.getOrNull(index)
            val top = if (menuView != null) {
                val menuLocation = IntArray(2)
                menuView.getLocationOnScreen(menuLocation)
                val menuCenterY = menuLocation[1] - parentLocation[1] + menuView.height / 2
                alignedAlarmCountdownTop(menuCenterY, rowHeight, previousBottom, spacing)
            } else {
                previousBottom?.plus(spacing) ?: fallbackTop
            }
            val params = row.layoutParams as? FrameLayout.LayoutParams ?: return@forEachIndexed
            params.gravity = countdownGravity or Gravity.TOP
            params.topMargin = top
            row.layoutParams = params
            previousBottom = top + rowHeight
        }
    }

    override fun onPause() {
        wallpaperTicker?.cancel()
        wallpaperTicker = null
        alarmTicker?.cancel()
        alarmTicker = null
        alarmRefreshJob?.cancel()
        alarmRefreshJob = null
        batteryReceiver?.let { requireContext().unregisterReceiver(it) }
        batteryReceiver = null
        binding.batteryLevel?.let { view ->
            view.removeCallbacks(batteryBlinkRunnable)
            view.alpha = 0.8f
        }
        batteryBlinkRunnable = null
        super.onPause()
    }

    private fun updateBatteryLevel() {
        val battery = binding.batteryLevel ?: return
        val level = (requireContext().getSystemService(Context.BATTERY_SERVICE) as? BatteryManager)
            ?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
            ?.coerceIn(0, 100) ?: return
        battery.text = level.toString()
        val color = when {
            level >= 40 -> 0xFF4CAF50.toInt()
            level >= 20 -> 0xFFFF9800.toInt()
            else -> 0xFFF44336.toInt()
        }
        battery.backgroundTintList = ColorStateList.valueOf(color)
        battery.setTextColor(color)
        battery.removeCallbacks(batteryBlinkRunnable)
        if (level < 10) {
            batteryBlinkRunnable = object : Runnable {
                override fun run() {
                    battery.alpha = if (battery.alpha < 0.5f) 0.8f else 0.15f
                    battery.postDelayed(this, 600)
                }
            }
            battery.post(batteryBlinkRunnable)
        } else {
            batteryBlinkRunnable = null
            battery.alpha = 0.8f
        }
    }

    override fun onClick(view: View) {
        when (view.id) {
            // Home button for recents feature disabled
            // R.id.recents -> {}
            R.id.clock -> openClockApp()
            R.id.date -> openCalendarApp()
            R.id.setDefaultLauncher -> viewModel.resetLauncherLiveData.call()
            R.id.tvScreenTime -> openScreenTimeDigitalWellbeing()
            R.id.wallpaperInfo -> showWallpaperInfoDialog()

            else -> {
                try { // Launch app
                    val appLocation = view.tag.toString().toInt()
                    if (appLocation == -1) {
                        val slots = visibleHomeSlots()
                        val pageCount = homePageCount(slots.size, Constants.HOME_SLOT_COUNT)
                        homePage = (homePage + 1) % pageCount
                        populateHomeScreen(false)
                        return
                    }
                    homeAppClicked(appLocation)
                } catch (e: Exception) {
                    e.printStackTrace()
                }
            }
        }
    }

    private fun openClockApp() {
        if (prefs.clockAppPackage.isBlank())
            openAlarmApp(requireContext())
        else
            launchApp(
                "Clock",
                prefs.clockAppPackage,
                prefs.clockAppClassName,
                prefs.clockAppUser
            )
    }

    private fun openCalendarApp() {
        if (prefs.calendarAppPackage.isBlank())
            openCalendar(requireContext())
        else
            launchApp(
                "Calendar",
                prefs.calendarAppPackage,
                prefs.calendarAppClassName,
                prefs.calendarAppUser
            )
    }

    private fun slotOf(view: View, fallback: Int): Int = (view.tag as? Int)?.takeIf { it > 0 } ?: fallback

    private var homePage = 0

    override fun onLongClick(view: View): Boolean {
        when (view.id) {
            R.id.homeApp1 -> showSlotMenu(slotOf(view, 1))
            R.id.homeApp2 -> showSlotMenu(slotOf(view, 2))
            R.id.homeApp3 -> showSlotMenu(slotOf(view, 3))
            R.id.homeApp4 -> showSlotMenu(slotOf(view, 4))
            R.id.homeApp5 -> showSlotMenu(slotOf(view, 5))
            R.id.homeApp6 -> showSlotMenu(slotOf(view, 6))
            R.id.homeApp7 -> showSlotMenu(slotOf(view, 7))
            R.id.homeApp8 -> showSlotMenu(slotOf(view, 8))
            R.id.clock -> {
                showAppList(Constants.FLAG_SET_CLOCK_APP)
                prefs.clockAppPackage = ""
                prefs.clockAppClassName = ""
                prefs.clockAppUser = ""
            }

            R.id.date -> {
                showAppList(Constants.FLAG_SET_CALENDAR_APP)
                prefs.calendarAppPackage = ""
                prefs.calendarAppClassName = ""
                prefs.calendarAppUser = ""
            }

            R.id.tvScreenTime -> {
                showAppList(Constants.FLAG_SET_SCREEN_TIME_APP)
                prefs.screenTimeAppPackage = ""
                prefs.screenTimeAppClassName = ""
                prefs.screenTimeAppUser = ""
            }

            R.id.setDefaultLauncher -> {
                prefs.hideSetDefaultLauncher = true
                binding.setDefaultLauncher.visibility = View.GONE
                if (viewModel.isOlauncherDefault.value != true) {
                    requireContext().showToast(R.string.set_as_default_launcher)
                    findNavController().navigate(R.id.action_mainFragment_to_settingsFragment)
                }
            }
        }
        return true
    }

    private fun initObservers() {
        if (prefs.firstSettingsOpen) {
            binding.firstRunTips.visibility = View.VISIBLE
            binding.setDefaultLauncher.visibility = View.GONE
        } else binding.firstRunTips.visibility = View.GONE

        viewModel.refreshHome.observe(viewLifecycleOwner) {
            populateHomeScreen(it)
        }
        viewModel.isOlauncherDefault.observe(viewLifecycleOwner, Observer {
            if (it != true) {
                prefs.homeBottomAlignment = false
                setHomeAlignment()
            }
            val appEvent = prefs.lastAppEvent
            if (appEvent.isNotBlank()) {
                val msg = if (appEvent.startsWith("app_added:"))
                    getString(R.string.app_event_added, appEvent.removePrefix("app_added:"))
                else
                    getString(R.string.app_event_removed, appEvent.removePrefix("app_removed:"))
                binding.firstRunTips.text = msg
                binding.firstRunTips.visibility = View.VISIBLE
                return@Observer
            }
            if (binding.firstRunTips.isVisible) return@Observer
            binding.setDefaultLauncher.isVisible = it.not() && prefs.hideSetDefaultLauncher.not()
        })
        viewModel.homeAppAlignment.observe(viewLifecycleOwner) {
            setHomeAlignment(it)
        }
        viewModel.toggleDateTime.observe(viewLifecycleOwner) {
            populateDateTime()
        }
        viewModel.screenTimeValue.observe(viewLifecycleOwner) {
            it?.let { binding.tvScreenTime.text = it }
        }
        // Home button for recents feature disabled
        // viewModel.showRecentApps.observe(viewLifecycleOwner) {
        //     binding.recents.performClick()
        // }
    }

    private fun initSwipeTouchListener() {
        val context = requireContext()
        binding.mainLayout.setOnTouchListener(getSwipeGestureListener(context))
        binding.homeApp1.setOnTouchListener(getViewSwipeTouchListener(context, binding.homeApp1))
        binding.homeApp2.setOnTouchListener(getViewSwipeTouchListener(context, binding.homeApp2))
        binding.homeApp3.setOnTouchListener(getViewSwipeTouchListener(context, binding.homeApp3))
        binding.homeApp4.setOnTouchListener(getViewSwipeTouchListener(context, binding.homeApp4))
        binding.homeApp5.setOnTouchListener(getViewSwipeTouchListener(context, binding.homeApp5))
        binding.homeApp6.setOnTouchListener(getViewSwipeTouchListener(context, binding.homeApp6))
        binding.homeApp7.setOnTouchListener(getViewSwipeTouchListener(context, binding.homeApp7))
        binding.homeApp8.setOnTouchListener(getViewSwipeTouchListener(context, binding.homeApp8))
    }

    private fun initClickListeners() {
        // Home button for recents feature disabled
        // binding.recents.setOnClickListener(this)
        binding.clock.setOnClickListener(this)
        binding.date.setOnClickListener(this)
        binding.clock.setOnLongClickListener(this)
        binding.date.setOnLongClickListener(this)
        binding.setDefaultLauncher.setOnClickListener(this)
        binding.setDefaultLauncher.setOnLongClickListener(this)
        binding.tvScreenTime.setOnClickListener(this)
        binding.tvScreenTime.setOnLongClickListener(this)
        binding.wallpaperInfo.setOnClickListener(this)

        // These fire only on d-pad/keyboard events; touch is consumed by ViewSwipeTouchListener
        binding.homeApp1.setOnClickListener(this)
        binding.homeApp2.setOnClickListener(this)
        binding.homeApp3.setOnClickListener(this)
        binding.homeApp4.setOnClickListener(this)
        binding.homeApp5.setOnClickListener(this)
        binding.homeApp6.setOnClickListener(this)
        binding.homeApp7.setOnClickListener(this)
        binding.homeApp8.setOnClickListener(this)
        binding.homeApp1.setOnLongClickListener(this)
        binding.homeApp2.setOnLongClickListener(this)
        binding.homeApp3.setOnLongClickListener(this)
        binding.homeApp4.setOnLongClickListener(this)
        binding.homeApp5.setOnLongClickListener(this)
        binding.homeApp6.setOnLongClickListener(this)
        binding.homeApp7.setOnLongClickListener(this)
        binding.homeApp8.setOnLongClickListener(this)
    }

    private fun setHomeAlignment(horizontalGravity: Int = prefs.homeAlignment) {
        val verticalGravity = if (prefs.homeBottomAlignment) Gravity.BOTTOM else Gravity.CENTER_VERTICAL
        binding.homeAppsLayout.gravity = horizontalGravity or verticalGravity
        binding.dateTimeLayout.gravity = horizontalGravity
        binding.homeApp1.gravity = horizontalGravity
        binding.homeApp2.gravity = horizontalGravity
        binding.homeApp3.gravity = horizontalGravity
        binding.homeApp4.gravity = horizontalGravity
        binding.homeApp5.gravity = horizontalGravity
        binding.homeApp6.gravity = horizontalGravity
        binding.homeApp7.gravity = horizontalGravity
        binding.homeApp8.gravity = horizontalGravity
        val countdownGravity = oppositeHomeAlignment(horizontalGravity)
        alarmCountdownViews.forEach {
            it.row.gravity = countdownGravity
            it.station.gravity = countdownGravity
            it.countdown.gravity = countdownGravity
            val params = it.row.layoutParams as? FrameLayout.LayoutParams
            if (params != null) {
                params.gravity = countdownGravity or Gravity.TOP
                it.row.layoutParams = params
            }
        }
        groupTileViews.forEach { (it as TextView).gravity = horizontalGravity }
        scheduleAlarmCountdownPosition()
    }

    private fun populateDateTime() {
        binding.dateTimeLayout.isVisible =
            prefs.dateTimeVisibility != Constants.DateTime.OFF || prefs.getWatchedDepartures().isNotEmpty()
        binding.clock.isVisible = Constants.DateTime.isTimeVisible(prefs.dateTimeVisibility)
        binding.date.isVisible = Constants.DateTime.isDateVisible(prefs.dateTimeVisibility)

//        var dateText = SimpleDateFormat("EEE, d MMM", Locale.getDefault()).format(Date())
        val dateFormat = SimpleDateFormat("EEE, d MMM", Locale.getDefault())
        var dateText = dateFormat.format(Date())

        if (!prefs.showStatusBar) {
            val battery = (requireContext().getSystemService(Context.BATTERY_SERVICE) as BatteryManager)
                .getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
            if (battery > 0)
                dateText = getString(R.string.day_battery, dateText, battery)
        }
        binding.date.text = dateText.replace(".,", ",")
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun populateScreenTime() {
        if (requireContext().appUsagePermissionGranted().not()) return

        viewModel.getTodaysScreenTime()
        binding.tvScreenTime.visibility = View.VISIBLE

        val isLandscape = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        val horizontalMargin = if (isLandscape) 64.dpToPx() else 10.dpToPx()
        val marginTop = if (isLandscape) {
            if (prefs.dateTimeVisibility == Constants.DateTime.DATE_ONLY) 36.dpToPx() else 56.dpToPx()
        } else {
            if (prefs.dateTimeVisibility == Constants.DateTime.DATE_ONLY) 45.dpToPx() else 72.dpToPx()
        }
        val params = FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.WRAP_CONTENT,
            FrameLayout.LayoutParams.WRAP_CONTENT
        ).apply {
            topMargin = marginTop
            marginStart = horizontalMargin
            marginEnd = horizontalMargin
            gravity = if (prefs.homeAlignment == Gravity.END) Gravity.START else Gravity.END
        }
        binding.tvScreenTime.layoutParams = params
        binding.tvScreenTime.setPadding(10.dpToPx())
    }

    private fun populateHomeScreen(appCountUpdated: Boolean) {
        if (appCountUpdated) hideHomeApps()
        populateDateTime()
        populateWallpaperInfo()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q)
            populateScreenTime()

        applyHomeTextStyle()

        val group = currentGroup()
        if (group != null) {
            populateGroupTiles(group)
            applyHomeTextStyle()
            scheduleAlarmCountdownPosition()
            return
        }
        resetGroupState()

        clearGroupTiles()
        val views = homeSlotViews()
        val pageSize = Constants.HOME_SLOT_COUNT
        val slots = visibleHomeSlots()
        val pageCount = homePageCount(slots.size, pageSize)
        homePage = homePage.coerceIn(0, pageCount - 1)
        val showPager = slots.size > pageSize
        val pageSlots = if (showPager) {
            slots.subList(
                homePage * (pageSize - 1),
                minOf((homePage + 1) * (pageSize - 1), slots.size),
            )
        } else {
            slots
        }
        views.forEachIndexed { index, view ->
            if (showPager && index == pageSize - 1) {
                view.visibility = View.VISIBLE
                view.tag = -1
                view.text = "(${homePage + 1}/$pageCount)"
                return@forEachIndexed
            }
            val slot = pageSlots.getOrNull(index)
            if (slot == null) {
                view.visibility = View.GONE
                return@forEachIndexed
            }
            view.visibility = View.VISIBLE
            view.tag = slot
            when (val tile = prefs.getSlotTile(slot)) {
                is HomeTile.Group -> view.text = tile.label
                is HomeTile.App -> {
                    val installed = setHomeAppText(
                        view,
                        tile.label,
                        tile.packageName,
                        tile.user,
                        tile.isShortcut,
                        tile.shortcutId,
                    )
                    if (!installed) {
                        prefs.clearHomeApp(slot)
                        view.text = ""
                    }
                }
                HomeTile.Empty -> view.text = ""
            }
        }
        scheduleAlarmCountdownPosition()
    }

    private fun applyHomeTextStyle() {
        val spec = prefs.textStyle(requireContext())
        homeSlotViews().forEach { it.applyTextStyle(spec) }
        binding.clock.applyTextStyle(spec)
        binding.date.applyTextStyle(spec)
        binding.tvScreenTime.applyTextStyle(spec)
        binding.firstRunTips.applyTextStyle(spec)
        binding.setDefaultLauncher.applyTextStyle(spec)
        groupTileViews.forEach { (it as TextView).applyTextStyle(spec) }
        binding.wallpaperInfo.imageTintList = spec.textColor?.let { ColorStateList.valueOf(it) }
    }


    private fun setHomeAppText(
        textView: TextView,
        appName: String,
        packageName: String,
        userString: String,
        isShortcut: Boolean,
        shortcutId: String?,
    ): Boolean {
        // Get user handle for the app/shortcut
        val userHandle = getUserHandleFromString(requireContext(), userString)

        // If it's a shortcut, verify it still exists
        if (isShortcut) {
            val launcherApps = requireContext().getSystemService(Context.LAUNCHER_APPS_SERVICE) as LauncherApps

            // Query for the specific shortcut
            val query = LauncherApps.ShortcutQuery().apply {
                setPackage(packageName)
                setQueryFlags(LauncherApps.ShortcutQuery.FLAG_MATCH_PINNED)
            }

            try {
                val shortcuts = launcherApps.getShortcuts(query, userHandle)
                // Check if our shortcut still exists
                if (shortcuts?.any { it.id == shortcutId } == true) {
                    textView.text = appName
                    return true
                }
                textView.text = ""
                return false
            } catch (e: Exception) {
                e.printStackTrace()
                textView.text = ""
                return false
            }
        }

        // Regular app check
        if (isPackageInstalled(requireContext(), packageName, userString)) {
            textView.text = appName
            return true
        }
        textView.text = ""
        return false
    }

    private fun requestWallpaperInfoIfMissing() {
        if (!PublicDomainWallpaper.isPublicDomainSource(prefs.wallpaperSource)) {
            wallpaperInfoRequested = false
            binding.wallpaperInfo.isVisible = false
            return
        }
        if (prefs.wallpaperIntervalMinutes == 0) {
            populateWallpaperInfo()
            return
        }
        if (wallpaperInfoRequested) return
        if (wallpaperInfoVisible(prefs.wallpaperSource, prefs.dailyWallpaperUrl, prefs.getWallpaperInfo())) return
        wallpaperInfoRequested = true
        viewModel.rotateWallpaperNow()
    }

    private fun populateWallpaperInfo() {
        val visible = wallpaperInfoVisible(
            prefs.wallpaperSource,
            prefs.dailyWallpaperUrl,
            prefs.getWallpaperInfo(),
            onDemand = prefs.wallpaperIntervalMinutes == 0,
        )
        binding.wallpaperInfo.isVisible = visible
        if (visible) wallpaperInfoRequested = false
        binding.dateTimeLayout.isVisible = true
    }

    private fun showWallpaperInfoDialog() {
        if (!PublicDomainWallpaper.isPublicDomainSource(prefs.wallpaperSource)) return
        val info = prefs.getWallpaperInfo()
        val currentInfo = info?.takeIf {
            wallpaperInfoVisible(prefs.wallpaperSource, prefs.dailyWallpaperUrl, it)
        }
        if (prefs.wallpaperIntervalMinutes == 0 && currentInfo == null) {
            requireContext().createDialog(
                title = R.string.wallpaper_info_title,
                action = R.string.wallpaper_info_next,
                message = R.string.wallpaper_info_on_demand_message,
                onAction = { viewModel.rotateWallpaperNow() },
            ).showRespectingStatusBar()
            return
        }
        if (currentInfo == null) {
            populateWallpaperInfo()
            return
        }
        val message = if (currentInfo.details.isBlank()) currentInfo.title
        else "${currentInfo.title}\n\n${currentInfo.details}"
        val dialog = requireContext().createDialog(
            title = R.string.wallpaper_info_title,
            action = R.string.wallpaper_info_open,
            messageText = message,
            neutral = R.string.wallpaper_info_next,
            onNeutral = { viewModel.rotateWallpaperNow() },
            onAction = {
                if (currentInfo.hasSourcePage) requireContext().openUrl(currentInfo.sourcePage)
            },
        )
        dialog.showRespectingStatusBar()
    }

    private fun startWallpaperTicker() {
        wallpaperTicker?.cancel()
        wallpaperTicker = null
        if (!prefs.dailyWallpaper) return
        val intervalMinutes = prefs.wallpaperIntervalMinutes
        if (intervalMinutes >= Constants.MIN_PERIODIC_WALLPAPER_MINUTES) return

        wallpaperTicker = viewLifecycleOwner.lifecycleScope.launch {
            var nextAttempt = 0L
            while (isActive) {
                delay(WALLPAPER_TICK_MS)
                val now = System.currentTimeMillis()
                val intervalMillis = intervalMinutes * 60_000L
                val due = prefs.lastWallpaperChange == 0L ||
                        now - prefs.lastWallpaperChange >= intervalMillis
                if (prefs.dailyWallpaper && due && now >= nextAttempt) {
                    nextAttempt = now + intervalMillis
                    viewModel.rotateWallpaperNow()
                }
            }
        }
    }

    private fun hideHomeApps() {
        clearGroupTiles()
        homeSlotViews().forEach { it.visibility = View.GONE }
    }

    private fun homeSlotViews(): List<TextView> = listOf(
        binding.homeApp1,
        binding.homeApp2,
        binding.homeApp3,
        binding.homeApp4,
        binding.homeApp5,
        binding.homeApp6,
        binding.homeApp7,
        binding.homeApp8,
    )

    private fun clearGroupTiles() {
        groupTileViews.forEach { binding.homeAppsLayout.removeView(it) }
        groupTileViews.clear()
    }

    private fun currentGroup(): HomeTile.Group? {
        if (openSlot == 0) return null
        return prefs.getHomeGroup(openSlot)?.groupAt(openPath)
    }

    private fun occupiedHomeSlots(): Set<Int> = (1..Constants.MAX_HOME_SLOTS)
        .filter { prefs.getSlotTile(it) !is HomeTile.Empty }
        .toSet()

    private fun visibleHomeSlots(): List<Int> = homeVisibleSlots(
        occupiedHomeSlots(),
        Constants.HOME_SLOT_COUNT,
        Constants.MAX_HOME_SLOTS,
    )

    private fun showNewSlotAppList() {
        val slot = firstEmptyHomeSlot(occupiedHomeSlots(), Constants.MAX_HOME_SLOTS)
        if (slot == null) {
            requireContext().showToast(R.string.group_level_full)
            return
        }
        showAppList(Constants.homeAppFlag(slot), false, true)
    }

    private fun topLevelPageForSlot(slot: Int): Int {
        val slots = visibleHomeSlots()
        val index = slots.indexOf(slot)
        return if (index < 0) 0 else homePageForIndex(index, slots.size, Constants.HOME_SLOT_COUNT)
    }

    private fun openHomeLocation(location: HomeAppLocation) {
        when (location) {
            is HomeAppLocation.TopLevel -> {
                resetGroupState()
                homePage = topLevelPageForSlot(location.slot)
            }
            is HomeAppLocation.InGroup -> {
                val root = prefs.getHomeGroup(location.slot)
                val parent = root?.groupAt(location.parentPath)
                if (root == null || parent == null) {
                    resetGroupState()
                    homePage = 0
                } else {
                    homePage = topLevelPageForSlot(location.slot)
                    openSlot = location.slot
                    openPath.clear()
                    openPath.addAll(location.parentPath)
                    backCallback.isEnabled = true
                    var path = emptyList<Int>()
                    for (index in location.parentPath) {
                        val group = root.groupAt(path) ?: break
                        groupPages[groupPageKey(location.slot, path)] = homePageForIndex(
                            index,
                            group.children.size,
                            Constants.HOME_SLOT_COUNT,
                        )
                        path = path + index
                    }
                    groupPages[groupPageKey(location.slot, location.parentPath)] = homePageForIndex(
                        location.childIndex,
                        parent.children.size,
                        Constants.HOME_SLOT_COUNT,
                    )
                }
            }
        }
        populateHomeScreen(false)
    }

    private fun openGroup(slot: Int, path: List<Int> = emptyList()) {
        openSlot = slot
        openPath.clear()
        openPath.addAll(path)
        backCallback.isEnabled = true
        populateHomeScreen(false)
    }

    private fun resetGroupState() {
        if (openSlot == 0) return
        openSlot = 0
        openPath.clear()
        backCallback.isEnabled = false
    }

    private val groupPages = mutableMapOf<String, Int>()

    private fun groupPageKey(slot: Int = openSlot, path: List<Int> = openPath): String =
        "$slot:${path.joinToString("/")}"

    private fun populateGroupTiles(group: HomeTile.Group) {
        homeSlotViews().forEach { it.visibility = View.GONE }
        clearGroupTiles()
        val pageSize = Constants.HOME_SLOT_COUNT
        val total = group.children.size
        val key = groupPageKey()
        if (total <= pageSize) {
            groupPages.remove(key)
            group.children.forEachIndexed { index, tile -> addGroupTileView(tile, index) }
            scheduleAlarmCountdownPosition()
            return
        }
        val pageCount = homePageCount(total, pageSize)
        val page = (groupPages[key] ?: 0).coerceIn(0, pageCount - 1)
        groupPages[key] = page
        val from = page * (pageSize - 1)
        val visible = group.children.subList(from, minOf(from + pageSize - 1, total))
        visible.forEachIndexed { i, tile -> addGroupTileView(tile, from + i) }
        val more = layoutInflater
            .inflate(R.layout.adapter_home_tile, binding.homeAppsLayout, false) as TextView
        more.text = "(${page + 1}/$pageCount)"
        more.gravity = prefs.homeAlignment
        more.tag = -1
        more.applyTextStyle(prefs.textStyle(requireContext()))
        more.setOnTouchListener(object : ViewSwipeTouchListener(requireContext(), more) {
            override fun onClick(view: View) {
                groupPages[key] = (page + 1) % pageCount
                currentGroup()?.let { populateGroupTiles(it) }
            }
        })
        binding.homeAppsLayout.addView(more)
        groupTileViews.add(more)
        scheduleAlarmCountdownPosition()
    }

    private fun addGroupTileView(tile: HomeTile, index: Int) {
        val view = layoutInflater
            .inflate(R.layout.adapter_home_tile, binding.homeAppsLayout, false) as TextView
        view.text = tile.label
        view.gravity = prefs.homeAlignment
        view.tag = index
        view.applyTextStyle(prefs.textStyle(requireContext()))
        view.setOnTouchListener(getGroupTileTouchListener(requireContext(), view))
        binding.homeAppsLayout.addView(view)
        groupTileViews.add(view)
    }

    private fun getGroupTileTouchListener(context: Context, view: View): View.OnTouchListener {
        return object : ViewSwipeTouchListener(context, view) {
            override fun onSwipeLeft() {
                super.onSwipeLeft()
                openSwipeLeftApp()
            }

            override fun onSwipeRight() {
                super.onSwipeRight()
                openSwipeRightApp()
            }

            override fun onSwipeUp() {
                super.onSwipeUp()
                showAppList(Constants.FLAG_LAUNCH_APP)
            }

            override fun onSwipeDown() {
                super.onSwipeDown()
                expandNotificationDrawer(requireContext())
            }

            override fun onClick(view: View) {
                onGroupTileClick(view.tag as Int)
            }

            override fun onLongClick(view: View) {
                showTileMenu(view)
            }

            override fun onDragStart(view: View): Boolean = startTileDrag(view)

            override fun onDragMove(view: View, offsetY: Float) = moveTileDrag(view, offsetY)

            override fun onDragEnd(view: View, moved: Boolean) = endTileDrag(view, moved)
        }
    }

    private fun startTileDrag(view: View): Boolean {
        val index = view.tag as? Int ?: return false
        val group = currentGroup() ?: return false
        if (group.children.size < 2) return false
        dragTile = view
        dragFromIndex = index
        dragToIndex = index
        view.alpha = 0.6f
        view.translationZ = 6f * resources.displayMetrics.density
        return true
    }

    private fun moveTileDrag(view: View, offsetY: Float) {
        if (dragTile !== view) return
        view.translationY = offsetY
        dragToIndex = dropIndexFor(view, offsetY)
    }

    private fun endTileDrag(view: View, moved: Boolean) {
        if (dragTile !== view) return
        val from = dragFromIndex
        val to = dragToIndex
        dragTile = null
        dragFromIndex = -1
        dragToIndex = -1
        view.translationY = 0f
        view.translationZ = 0f
        view.alpha = 1f
        if (!moved) {
            showTileMenu(view)
            return
        }
        if (from < 0 || to < 0 || from == to) return
        binding.homeAppsLayout.post { mutateCurrentGroup { it.move(from, to) } }
    }

    private fun dropIndexFor(view: View, offsetY: Float): Int {
        val center = view.top + offsetY + view.height / 2f
        var index = 0
        groupTileViews.forEach { other ->
            if (other !== view && other.top + other.height / 2f < center) index++
        }
        return index
    }

    private fun onGroupTileClick(index: Int) {
        val group = currentGroup() ?: return
        when (val tile = group.children.getOrNull(index)) {
            is HomeTile.App -> launchAppOrShortcut(
                appName = tile.label,
                packageName = tile.packageName,
                activityClassName = tile.activityClassName.ifBlank { null },
                shortcutId = tile.shortcutId,
                isShortcut = tile.isShortcut,
                userString = tile.user,
            )

            is HomeTile.Group -> openGroup(openSlot, openPath + index)

            else -> requestAppForTile(index)
        }
    }

    private fun showTileMenu(view: View) {
        val index = view.tag as? Int ?: return
        val group = currentGroup() ?: return
        val tile = group.children.getOrNull(index) ?: return
        val appTile = tile as? HomeTile.App
        val groupTile = tile as? HomeTile.Group
        val customName = appTile != null && hasCustomName(appTile)
        val shortcuts = if (appTile != null) appShortcuts(appTile) else emptyList()
        view.showPopupMenu(
            configure = { menu ->
                var order = if (appTile != null) addAppSpecificEntries(menu, appTile, shortcuts) else 0
                menu.add(Menu.NONE, MENU_TILE_APP, order++, R.string.tile_choose_app_or_group)
                if (appTile != null)
                    menu.add(Menu.NONE, MENU_TILE_RENAME, order++, R.string.tile_rename_title)
                if (customName)
                    menu.add(Menu.NONE, MENU_TILE_RESET, order++, R.string.tile_rename_reset)
                if (groupTile != null)
                    menu.add(Menu.NONE, MENU_TILE_GROUP, order++, R.string.group_rename_title)
                if (tile !is HomeTile.Empty) {
                    menu.add(Menu.NONE, MENU_TILE_COPY, order++, R.string.copy)
                    menu.add(Menu.NONE, MENU_TILE_CUT, order++, R.string.tile_cut)
                }
                if (pendingMove != null)
                    menu.add(Menu.NONE, MENU_TILE_PASTE, order++, R.string.tile_paste)
                menu.add(Menu.NONE, MENU_TILE_ADD, order++, R.string.tile_add)
                menu.add(Menu.NONE, MENU_TILE_DELETE, order++, R.string.tile_delete)
            },
        ) { item ->
            when {
                item.itemId == MENU_TILE_APP_INFO && appTile != null -> openAppInfo(appTile)
                item.itemId == MENU_TILE_UNINSTALL && appTile != null -> requireContext().uninstall(appTile.packageName)
                item.itemId >= MENU_SHORTCUT_BASE && appTile != null ->
                    launchAppShortcut(appTile, shortcuts.getOrNull(item.itemId - MENU_SHORTCUT_BASE) ?: return@showPopupMenu)
                else -> when (item.itemId) {
                MENU_TILE_APP -> requestAppForTile(index)
                MENU_TILE_RENAME -> renameGroupAppTile(index)
                MENU_TILE_RESET -> resetGroupAppName(index)
                MENU_TILE_GROUP -> renameGroupTile(index)
                MENU_TILE_COPY -> if (tile !is HomeTile.Empty) {
                    setPendingClipboard(MoveSource.Tree(openSlot, openPath + index), tile, TileTransferMode.COPY)
                }
                MENU_TILE_CUT -> if (tile !is HomeTile.Empty) {
                    setPendingClipboard(MoveSource.Tree(openSlot, openPath + index), tile, TileTransferMode.CUT)
                }
                MENU_TILE_PASTE -> pastePending(MoveSource.Tree(openSlot, openPath + index))
                MENU_TILE_ADD -> addEmptyTile()
                MENU_TILE_DELETE -> mutateCurrentGroup { it.removeAt(index) }
                }
            }
        }
    }

    private fun showSlotMenu(slot: Int) {
        val tile = prefs.getSlotTile(slot)
        val hasLaterTile = tile is HomeTile.Empty && (slot + 1..Constants.MAX_HOME_SLOTS).any {
            prefs.getSlotTile(it) !is HomeTile.Empty
        }
        if (tile is HomeTile.Empty && pendingMove == null && !hasLaterTile) {
            showAppList(Constants.homeAppFlag(slot), false, true)
            return
        }
        val anchor = homeSlotViews().firstOrNull { it.tag == slot } ?: return
        val appTile = tile as? HomeTile.App
        val groupTile = tile as? HomeTile.Group
        val customName = appTile != null && hasCustomName(appTile)
        val shortcuts = if (appTile != null) appShortcuts(appTile) else emptyList()
        anchor.showPopupMenu(
            configure = { menu ->
                var order = if (appTile != null) addAppSpecificEntries(menu, appTile, shortcuts) else 0
                menu.add(Menu.NONE, MENU_TILE_APP, order++, R.string.tile_choose_app_or_group)
                if (appTile != null)
                    menu.add(Menu.NONE, MENU_TILE_RENAME, order++, R.string.tile_rename_title)
                if (customName)
                    menu.add(Menu.NONE, MENU_TILE_RESET, order++, R.string.tile_rename_reset)
                if (groupTile != null)
                    menu.add(Menu.NONE, MENU_TILE_GROUP, order++, R.string.group_rename_title)
                if (tile !is HomeTile.Empty) {
                    menu.add(Menu.NONE, MENU_TILE_COPY, order++, R.string.copy)
                    menu.add(Menu.NONE, MENU_TILE_CUT, order++, R.string.tile_cut)
                }
                if (pendingMove != null)
                    menu.add(Menu.NONE, MENU_TILE_PASTE, order++, R.string.tile_paste)
                if (tile !is HomeTile.Empty)
                    menu.add(Menu.NONE, MENU_TILE_ADD, order++, R.string.tile_add)
                if (tile !is HomeTile.Empty || hasLaterTile)
                    menu.add(Menu.NONE, MENU_TILE_DELETE, order++, R.string.tile_delete)
            },
        ) { item ->
            when {
                item.itemId == MENU_TILE_APP_INFO && appTile != null -> openAppInfo(appTile)
                item.itemId == MENU_TILE_UNINSTALL && appTile != null -> requireContext().uninstall(appTile.packageName)
                item.itemId >= MENU_SHORTCUT_BASE && appTile != null ->
                    launchAppShortcut(appTile, shortcuts.getOrNull(item.itemId - MENU_SHORTCUT_BASE) ?: return@showPopupMenu)
                else -> when (item.itemId) {
                MENU_TILE_APP -> showAppList(
                    Constants.homeAppFlag(slot),
                    appTile != null,
                    true,
                )

                MENU_TILE_RENAME -> renameSlotApp(slot)
                MENU_TILE_RESET -> resetSlotAppName(slot)
                MENU_TILE_GROUP -> renameSlotGroup(slot)
                MENU_TILE_COPY -> if (tile !is HomeTile.Empty) {
                    setPendingClipboard(MoveSource.Slot(slot), tile, TileTransferMode.COPY)
                }
                MENU_TILE_CUT -> if (tile !is HomeTile.Empty) {
                    setPendingClipboard(MoveSource.Slot(slot), tile, TileTransferMode.CUT)
                }
                MENU_TILE_PASTE -> pastePending(MoveSource.Slot(slot))
                MENU_TILE_ADD -> showNewSlotAppList()
                MENU_TILE_DELETE -> deleteSlot(slot)
                }
            }
        }
    }

    private fun deleteSlot(slot: Int) {
        val lastOccupied = (1..Constants.MAX_HOME_SLOTS)
            .lastOrNull { prefs.getSlotTile(it) !is HomeTile.Empty } ?: 0
        if (lastOccupied == 0) {
            populateHomeScreen(false)
            return
        }
        val slots = (1..lastOccupied).associateWith { prefs.getSlotTile(it) }
        val updated = removeSlotTile(slots, slot)
        for (current in 1..lastOccupied) {
            prefs.setSlotTile(current, updated[current] ?: HomeTile.Empty)
        }
        populateHomeScreen(false)
    }

    private fun appShortcuts(tile: HomeTile.App): List<ShortcutInfo> = try {
        val launcherApps = requireContext().getSystemService(Context.LAUNCHER_APPS_SERVICE) as LauncherApps
        val user = getUserHandleFromString(requireContext(), tile.user)
        val query = LauncherApps.ShortcutQuery().apply {
            setPackage(tile.packageName)
            setQueryFlags(
                LauncherApps.ShortcutQuery.FLAG_MATCH_DYNAMIC or
                    LauncherApps.ShortcutQuery.FLAG_MATCH_MANIFEST or
                    LauncherApps.ShortcutQuery.FLAG_MATCH_PINNED
            )
        }
        launcherApps.getShortcuts(query, user)
            ?.sortedBy { (it.shortLabel ?: it.longLabel ?: it.id).toString().lowercase() }
            ?: emptyList()
    } catch (e: Exception) {
        emptyList()
    }

    private fun addDivider(menu: Menu, order: Int): Int {
        menu.add(Menu.NONE, Menu.NONE, order, "\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500").isEnabled = false
        return order + 1
    }

    private fun addAppSpecificEntries(menu: Menu, appTile: HomeTile.App, shortcuts: List<ShortcutInfo>): Int {
        var order = 0
        val infoItem = menu.add(Menu.NONE, MENU_TILE_APP_INFO, order++, R.string.tile_app_info)
        try {
            infoItem.icon = requireContext().packageManager.getApplicationIcon(appTile.packageName)
        } catch (e: Exception) {
            e.printStackTrace()
        }
        if (appTile.packageName != requireContext().packageName) {
            menu.add(Menu.NONE, MENU_TILE_UNINSTALL, order++, R.string.app_uninstall)
            order = addDivider(menu, order)
        } else {
            order = addDivider(menu, order)
        }
        shortcuts.forEachIndexed { i, sc ->
            menu.add(Menu.NONE, MENU_SHORTCUT_BASE + i, order++,
                sc.shortLabel?.toString()?.ifBlank { null } ?: sc.longLabel?.toString() ?: sc.id)
        }
        if (shortcuts.isNotEmpty()) order = addDivider(menu, order)
        return order
    }

    private fun openAppInfo(tile: HomeTile.App) {
        try {
            startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${tile.packageName}")))
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private fun launchAppShortcut(tile: HomeTile.App, shortcut: ShortcutInfo) {
        try {
            val launcherApps = requireContext().getSystemService(Context.LAUNCHER_APPS_SERVICE) as LauncherApps
            launcherApps.startShortcut(
                tile.packageName, shortcut.id, null, null,
                getUserHandleFromString(requireContext(), tile.user),
            )
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private fun hasCustomName(tile: HomeTile.App): Boolean {
        if (tile.isShortcut) return false
        val original = installedAppLabel(tile.packageName, tile.user)
        return original.isNotBlank() && original != tile.label
    }

    private fun installedAppLabel(packageName: String, userString: String): String {
        if (packageName.isBlank()) return ""
        val user = getUserHandleFromString(requireContext(), userString)
        return try {
            val launcherApps = requireContext().getSystemService(Context.LAUNCHER_APPS_SERVICE) as LauncherApps
            val activities = launcherApps.getActivityList(packageName, user)
            if (activities.isNotEmpty())
                activities.first().label.toString()
            else
                requireContext().packageManager
                    .getApplicationLabel(requireContext().packageManager.getApplicationInfo(packageName, 0))
                    .toString()
        } catch (e: Exception) {
            ""
        }
    }

    private fun renameGroupAppTile(index: Int) {
        val tile = currentGroup()?.children?.getOrNull(index) as? HomeTile.App ?: return
        showRenameTileDialog(tile) { label ->
            mutateCurrentGroup { it.updateTileAt(openPath + index) { tile.copy(label = label) } }
        }
    }

    private fun resetGroupAppName(index: Int) {
        val tile = currentGroup()?.children?.getOrNull(index) as? HomeTile.App ?: return
        val original = installedAppLabel(tile.packageName, tile.user)
        if (original.isBlank()) {
            requireContext().showToast(R.string.tile_rename_reset_failed)
            return
        }
        mutateCurrentGroup { it.updateTileAt(openPath + index) { tile.copy(label = original) } }
    }

    private fun renameGroupTile(index: Int) {
        val tile = currentGroup()?.children?.getOrNull(index) as? HomeTile.Group ?: return
        showGroupNameDialog(
            initialName = tile.label,
            title = R.string.group_rename_title,
            action = R.string.group_rename_action,
        ) { label ->
            mutateCurrentGroup { it.updateTileAt(openPath + index) { tile.copy(label = label) } }
        }
    }

    private fun renameSlotApp(slot: Int) {
        val tile = prefs.getSlotTile(slot) as? HomeTile.App ?: return
        showRenameTileDialog(tile) { label ->
            prefs.setSlotTile(slot, tile.copy(label = label))
            populateHomeScreen(false)
        }
    }

    private fun resetSlotAppName(slot: Int) {
        val tile = prefs.getSlotTile(slot) as? HomeTile.App ?: return
        val original = installedAppLabel(tile.packageName, tile.user)
        if (original.isBlank()) {
            requireContext().showToast(R.string.tile_rename_reset_failed)
            return
        }
        prefs.setSlotTile(slot, tile.copy(label = original))
        populateHomeScreen(false)
    }

    private fun renameSlotGroup(slot: Int) {
        val tile = prefs.getSlotTile(slot) as? HomeTile.Group ?: return
        showGroupNameDialog(
            initialName = tile.label,
            title = R.string.group_rename_title,
            action = R.string.group_rename_action,
        ) { label ->
            prefs.setSlotTile(slot, tile.copy(label = label))
            populateHomeScreen(false)
        }
    }

    private fun showRenameTileDialog(tile: HomeTile.App, onConfirm: (String) -> Unit) {
        showGroupNameDialog(
            initialName = tile.label,
            title = R.string.tile_rename_title,
            action = R.string.group_rename_action,
            hint = R.string.tile_name_hint,
            onConfirm = onConfirm,
        )
    }

    private fun addEmptyTile() {
        val group = currentGroup() ?: return
        mutateCurrentGroup { it.insertAt(it.children.size, HomeTile.Empty) }
    }

    private data class PendingClipboard(
        val source: MoveSource,
        val tile: HomeTile,
        val mode: TileTransferMode,
    )

    private var pendingMove: PendingClipboard? = null

    private fun setPendingClipboard(source: MoveSource, tile: HomeTile, mode: TileTransferMode) {
        pendingMove = PendingClipboard(source, tile, mode)
        requireContext().showToast(
            if (mode == TileTransferMode.COPY) R.string.tile_copied else R.string.tile_cut_pending
        )
    }

    private fun pastePending(target: MoveSource) {
        val (src, tile, mode) = pendingMove ?: return
        if (src == target) {
            pendingMove = null
            requireContext().showToast(R.string.tile_selected_cleared)
            return
        }
        if (src is MoveSource.Slot && target is MoveSource.Tree && src.slot == target.slot) {
            requireContext().showToast(R.string.tile_move_nowhere)
            return
        }
        if (src is MoveSource.Tree && (target !is MoveSource.Tree || src.slot != target.slot)) {
            val sourceRoot = prefs.getHomeGroup(src.slot)
            if (sourceRoot?.tileAt(src.path) == null) {
                requireContext().showToast(R.string.tile_move_nowhere)
                return
            }
        }
        when (target) {
            is MoveSource.Slot -> {
                val sourceSlot = when (src) {
                    is MoveSource.Slot -> src.slot
                    is MoveSource.Tree -> src.slot
                    is MoveSource.External -> 0
                }
                val lastOccupied = (1..Constants.MAX_HOME_SLOTS)
                    .lastOrNull { prefs.getSlotTile(it) !is HomeTile.Empty } ?: 0
                val readThrough = maxOf(
                    Constants.HOME_SLOT_COUNT,
                    target.slot,
                    sourceSlot,
                    lastOccupied,
                ).coerceAtMost(Constants.MAX_HOME_SLOTS)
                val slots = (1..readThrough).associateWith { prefs.getSlotTile(it) }
                val updated = transferSlotTile(
                    slots,
                    (src as? MoveSource.Slot)?.slot,
                    target.slot,
                    tile,
                    mode,
                    Constants.MAX_HOME_SLOTS,
                )
                if (updated == slots) {
                    requireContext().showToast(R.string.tile_move_nowhere)
                    return
                }
                val writeThrough = maxOf(readThrough, updated.keys.maxOrNull() ?: 0)
                for (slot in 1..writeThrough) {
                    prefs.setSlotTile(slot, updated[slot] ?: HomeTile.Empty)
                }
            }
            is MoveSource.Tree -> {
                val root = prefs.getHomeGroup(target.slot)
                if (root == null || root.groupAt(target.path.dropLast(1)) == null) {
                    requireContext().showToast(R.string.tile_move_nowhere)
                    return
                }
                val updated = if (src is MoveSource.Tree && src.slot == target.slot) {
                    transferChild(root, src.path, target.path, tile, mode)
                } else {
                    root.insertTileAt(target.path, tile)
                }
                if (updated == null || updated == root) {
                    requireContext().showToast(R.string.tile_move_nowhere)
                    return
                }
                prefs.setHomeGroup(target.slot, updated)
            }
            is MoveSource.External -> return
        }
        if (mode == TileTransferMode.CUT) {
            when (src) {
                is MoveSource.Slot -> if (target !is MoveSource.Slot) {
                    prefs.setSlotTile(src.slot, HomeTile.Empty)
                }
                is MoveSource.Tree -> if (target !is MoveSource.Tree || src.slot != target.slot) {
                    val sourceSlot = if (target is MoveSource.Slot && src.slot >= target.slot) {
                        src.slot + 1
                    } else {
                        src.slot
                    }
                    val root = prefs.getHomeGroup(sourceSlot) ?: return
                    prefs.setHomeGroup(sourceSlot, root.removeTileAt(src.path))
                }
                is MoveSource.External -> Unit
            }
        }
        pendingMove = null
        requireContext().showToast(
            if (mode == TileTransferMode.COPY) R.string.tile_pasted_copy else R.string.tile_pasted
        )
        populateHomeScreen(true)
    }

    private sealed interface MoveSource {
        data class Slot(val slot: Int) : MoveSource
        data class Tree(val slot: Int, val path: List<Int>) : MoveSource
        data object External : MoveSource
    }

    private sealed interface MoveLevel {
        data object Level1 : MoveLevel
        data class Tree(val slot: Int, val path: List<Int>) : MoveLevel
    }

    private fun showMoveMenu(anchor: View, index: Int) {
        val tile = currentGroup()?.children?.getOrNull(index) ?: return
        if (tile is HomeTile.Empty) return
        startMove(anchor, MoveSource.Tree(openSlot, openPath + index), tile)
    }

    private fun startMoveForSlot(slot: Int) {
        val tile = prefs.getSlotTile(slot)
        if (tile is HomeTile.Empty) {
            requireContext().showToast(R.string.tile_move_nowhere)
            return
        }
        val anchor = homeSlotViews().firstOrNull { it.tag == slot } ?: return
        startMove(anchor, MoveSource.Slot(slot), tile)
    }

    private fun startMove(anchor: View, source: MoveSource, tile: HomeTile) {
        val levels = moveLevels(source)
        var dialog: OlDialog? = null
        dialog = requireContext().createDialog(
            title = R.string.move_title,
            action = R.string.move_choose_level,
            message = R.string.move_explanation,
            content = { container ->
                LinearLayout(container.context).apply {
                    orientation = LinearLayout.VERTICAL
                    levels.forEach { (label, level) ->
                        addView(OutlinedTextView(context).apply {
                            text = label
                            gravity = prefs.appLabelAlignment
                            setPadding(12.dpToPx(), 8.dpToPx(), 12.dpToPx(), 8.dpToPx())
                            setTextSize(TypedValue.COMPLEX_UNIT_PX, resources.getDimension(R.dimen.text_large))
                            setOnClickListener {
                                dialog?.dismiss()
                                showMovePositions(anchor, source, tile, level)
                            }
                        })
                    }
                }
            },
            onAction = { showMoveLevels(anchor, source, tile) },
        )
        dialog.showRespectingStatusBar()
    }

    private fun moveSourceSlot(source: MoveSource): Int = when (source) {
        is MoveSource.Slot -> source.slot
        is MoveSource.Tree -> source.slot
        is MoveSource.External -> 0
    }

    private fun moveLevels(source: MoveSource): List<Pair<String, MoveLevel>> {
        val levels = mutableListOf<Pair<String, MoveLevel>>()
        levels.add(getString(R.string.move_level_one, Constants.MAX_HOME_SLOTS) to MoveLevel.Level1)
        val current = when (source) {
            is MoveSource.Tree -> source.path.dropLast(1)
            is MoveSource.Slot -> null
            is MoveSource.External -> null
        }
        val slots = when (source) {
            is MoveSource.Slot -> (1..Constants.MAX_HOME_SLOTS).toList()
            is MoveSource.Tree -> listOf(moveSourceSlot(source))
            is MoveSource.External -> emptyList()
        }
        for (slot in slots) {
            if (source is MoveSource.Slot && source.slot == slot &&
                prefs.getSlotTile(slot) is HomeTile.Group
            ) continue
            val root = prefs.getHomeGroup(slot) ?: continue
            val all = mutableListOf(emptyList<Int>() to root.label)
            all.addAll(root.groupDestinations())
            all.forEach { (path, label) ->
                if (source is MoveSource.Tree && path.size >= source.path.size &&
                    path.take(source.path.size) == source.path
                ) return@forEach
                val suffix = if (path == current) getString(R.string.move_level_current_suffix) else ""
                levels.add(getString(R.string.move_level_group, label, suffix) to MoveLevel.Tree(slot, path))
            }
        }
        return levels
    }

    private fun showMoveLevels(anchor: View, source: MoveSource, tile: HomeTile) {
        val levels = moveLevels(source)
        anchor.showPopupMenu(
            configure = { menu ->
                levels.forEachIndexed { index, (label, _) ->
                    menu.add(Menu.NONE, index, index, label)
                }
            },
        ) { item -> showMovePositions(anchor, source, tile, levels[item.itemId].second) }
    }

    private fun showMovePositions(
        anchor: View,
        source: MoveSource,
        tile: HomeTile,
        level: MoveLevel,
    ) {
        val positions = mutableListOf<Pair<String, Int?>>()
        when (level) {
            MoveLevel.Level1 -> {
                for (slot in 1..Constants.MAX_HOME_SLOTS) {
                    if (source is MoveSource.Slot && source.slot == slot) continue
                    val slotTile = prefs.getSlotTile(slot)
                    val label = if (slotTile is HomeTile.Empty)
                        getString(R.string.move_position_empty, slot)
                    else
                        getString(R.string.move_position_swap, slotTile.label.ifBlank { getString(R.string.move_empty_tile) })
                    positions.add(label to slot)
                }
            }

            is MoveLevel.Tree -> {
                val root = prefs.getHomeGroup(level.slot) ?: return
                val group = root.groupAt(level.path) ?: return
                val sourceHere = source is MoveSource.Tree &&
                        moveSourceSlot(source) == level.slot &&
                        source.path.dropLast(1) == level.path
                group.children.forEachIndexed { index, child ->
                    if (sourceHere && source.path.last() == index) return@forEachIndexed
                    val label = if (child is HomeTile.Empty) getString(R.string.move_empty_tile) else child.label
                    positions.add(getString(R.string.move_position_swap, label) to index)
                }
                positions.add(getString(R.string.move_position_end) to null)
            }
        }
        if (positions.isEmpty()) {
            requireContext().showToast(R.string.tile_move_nowhere)
            return
        }
        anchor.showPopupMenu(
            configure = { menu ->
                positions.forEachIndexed { index, (label, _) ->
                    menu.add(Menu.NONE, index, index, label)
                }
            },
        ) { item -> applyMove(source, level, positions[item.itemId].second, tile) }
    }

    private fun applyMove(source: MoveSource, level: MoveLevel, position: Int?, tile: HomeTile) {
        val maxEntries = Int.MAX_VALUE
        when (level) {
            MoveLevel.Level1 -> {
                val targetSlot = position ?: return
                val targetTile = prefs.getSlotTile(targetSlot)
                prefs.setSlotTile(targetSlot, tile)
                writeMoveSource(source, targetTile)
            }

            is MoveLevel.Tree -> {
                val root = prefs.getHomeGroup(level.slot) ?: return
                val targetPath = level.path + (position ?: root.groupAt(level.path)?.children?.size ?: 0)
                val updated = if (position == null) {
                    appendMove(source, root, level.path, tile, maxEntries)
                } else {
                    swapMove(source, root, level.path + position, tile)
                } ?: return
                prefs.setHomeGroup(level.slot, updated)
            }
        }
        populateHomeScreen(false)
    }

    private fun appendMove(
        source: MoveSource,
        root: HomeTile.Group,
        levelPath: List<Int>,
        tile: HomeTile,
        maxEntries: Int,
    ): HomeTile.Group? = when (source) {
        is MoveSource.Tree -> root.moveTileTo(source.path, levelPath, maxEntries)
        is MoveSource.Slot -> {
            prefs.setSlotTile(source.slot, HomeTile.Empty)
            root.appendToGroup(levelPath, tile)
        }
        is MoveSource.External -> root.appendToGroup(levelPath, tile)
    }

    private fun swapMove(
        source: MoveSource,
        root: HomeTile.Group,
        targetPath: List<Int>,
        tile: HomeTile,
    ): HomeTile.Group? = when (source) {
        is MoveSource.Tree -> root.swapTiles(source.path, targetPath)
        is MoveSource.Slot -> {
            val targetTile = root.tileAt(targetPath) ?: return null
            prefs.setSlotTile(source.slot, targetTile)
            root.updateTileAt(targetPath) { tile }
        }
        is MoveSource.External -> root.updateTileAt(targetPath) { tile }
    }

    private fun writeMoveSource(source: MoveSource, tile: HomeTile) {
        when (source) {
            is MoveSource.Slot -> prefs.setSlotTile(source.slot, tile)
            is MoveSource.Tree -> {
                val root = prefs.getHomeGroup(source.slot) ?: return
                prefs.setHomeGroup(source.slot, root.updateTileAt(source.path) { tile })
            }
            is MoveSource.External -> Unit
        }
    }

    private fun mutateCurrentGroup(transform: (HomeTile.Group) -> HomeTile.Group) {
        val root = prefs.getHomeGroup(openSlot) ?: return
        prefs.setHomeGroup(openSlot, root.updateGroupAt(openPath, transform))
        populateHomeScreen(false)
    }

    private fun requestAppForTile(index: Int) {
        exitGroupOnResume = true
        viewModel.getAppList(true)
        val args = bundleOf(
            Constants.Key.FLAG to Constants.FLAG_SET_HOME_APP_1,
            Constants.Key.GROUP_SLOT to openSlot,
            Constants.Key.GROUP_PATH to (openPath + index).toIntArray(),
        )
        findNavController().navigate(R.id.action_mainFragment_to_appListFragment, args)
    }

    private fun launchAppOrShortcut(
        appName: String,
        packageName: String,
        activityClassName: String?,
        shortcutId: String?,
        isShortcut: Boolean,
        userString: String,
        fallback: (() -> Unit)? = null,
    ) {
        if (appName.isEmpty()) {
            showLongPressToast()
            return
        }
        if (openSlot != 0) exitGroupOnResume = true
        if (isShortcut && !shortcutId.isNullOrEmpty()) {
            launchShortcut(
                packageName = packageName,
                shortcutId = shortcutId,
                shortcutLabel = appName,
                userString = userString
            )
        } else if (packageName.isNotEmpty()) {
            launchApp(
                appName = appName,
                packageName = packageName,
                activityClassName = activityClassName,
                userString = userString
            )
        } else {
            fallback?.invoke()
        }
    }

    private fun launchShortcut(shortcutId: String, packageName: String, shortcutLabel: String, userString: String) {
        viewModel.selectedApp(
            AppModel.PinnedShortcut(
                shortcutId = shortcutId,
                appLabel = shortcutLabel,
                user = getUserHandleFromString(requireContext(), userString),
                key = null,
                appPackage = packageName,
                isNew = false,
            ),
            Constants.FLAG_LAUNCH_APP
        )
    }

    private fun launchApp(appName: String, packageName: String, activityClassName: String?, userString: String) {
        viewModel.selectedApp(
            AppModel.App(
                appLabel = appName,
                key = null,
                appPackage = packageName,
                activityClassName = activityClassName,
                isNew = false,
                user = getUserHandleFromString(requireContext(), userString)
            ),
            Constants.FLAG_LAUNCH_APP
        )
    }

    private fun homeAppClicked(location: Int) {
        if (prefs.getHomeGroup(location) != null) {
            openGroup(location)
            return
        }
        launchAppOrShortcut(
            appName = prefs.getAppName(location),
            packageName = prefs.getAppPackage(location),
            activityClassName = prefs.getAppActivityClassName(location),
            shortcutId = prefs.getShortcutId(location),
            isShortcut = prefs.getIsShortcut(location),
            userString = prefs.getAppUser(location)
        )
    }

    private fun goBackOneLevel() {
        if (openSlot == 0) return
        if (openPath.isNotEmpty()) openPath.removeAt(openPath.lastIndex) else openSlot = 0
        backCallback.isEnabled = openSlot != 0
        populateHomeScreen(false)
    }

    private fun openSwipeRightApp() {
        if (!prefs.swipeRightEnabled) return
        launchAppOrShortcut(
            appName = prefs.appNameSwipeRight,
            packageName = prefs.appPackageSwipeRight,
            activityClassName = prefs.appActivityClassNameRight,
            shortcutId = prefs.shortcutIdSwipeRight,
            isShortcut = prefs.isShortcutSwipeRight,
            userString = prefs.appUserSwipeRight,
            fallback = { openDialerApp(requireContext()) }
        )
    }

    private fun openSwipeLeftApp() {
        if (!prefs.swipeLeftEnabled) return
        launchAppOrShortcut(
            appName = prefs.appNameSwipeLeft,
            packageName = prefs.appPackageSwipeLeft,
            activityClassName = prefs.appActivityClassNameSwipeLeft,
            shortcutId = prefs.shortcutIdSwipeLeft,
            isShortcut = prefs.isShortcutSwipeLeft,
            userString = prefs.appUserSwipeLeft,
            fallback = { openCameraApp(requireContext()) }
        )
    }

    private fun showAppList(flag: Int, rename: Boolean = false, includeHiddenApps: Boolean = false) {
        viewModel.getAppList(includeHiddenApps)
        try {
            findNavController().navigate(
                R.id.action_mainFragment_to_appListFragment,
                bundleOf(
                    Constants.Key.FLAG to flag,
                    Constants.Key.RENAME to rename
                )
            )
        } catch (e: Exception) {
            findNavController().navigate(
                R.id.appListFragment,
                bundleOf(
                    Constants.Key.FLAG to flag,
                    Constants.Key.RENAME to rename
                )
            )
            e.printStackTrace()
        }
    }

    private fun lockPhone() {
        requireActivity().runOnUiThread {
            try {
                deviceManager.lockNow()
            } catch (e: SecurityException) {
                requireContext().showToast(getString(R.string.please_turn_on_double_tap_to_unlock), Toast.LENGTH_LONG)
                findNavController().navigate(R.id.action_mainFragment_to_settingsFragment)
            } catch (e: Exception) {
                requireContext().showToast(getString(R.string.launcher_failed_to_lock_device), Toast.LENGTH_LONG)
                prefs.lockModeOn = false
            }
        }
    }

    private fun showStatusBar() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R)
            requireActivity().window.insetsController?.show(WindowInsets.Type.statusBars())
        else
            @Suppress("DEPRECATION", "InlinedApi")
            requireActivity().window.decorView.apply {
                systemUiVisibility = View.SYSTEM_UI_FLAG_LAYOUT_STABLE or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
            }
    }

    private fun hideStatusBar() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R)
            requireActivity().window.insetsController?.hide(WindowInsets.Type.statusBars())
        else {
            @Suppress("DEPRECATION")
            requireActivity().window.decorView.apply {
                systemUiVisibility = View.SYSTEM_UI_FLAG_IMMERSIVE or View.SYSTEM_UI_FLAG_FULLSCREEN
            }
        }
    }

    private fun changeAppTheme() {
        if (prefs.dailyWallpaper.not()) return
        val changedAppTheme = getChangedAppTheme(requireContext(), prefs.appTheme)
        prefs.appTheme = changedAppTheme
        if (prefs.dailyWallpaper) {
            setPlainWallpaperByTheme(requireContext(), changedAppTheme)
            viewModel.setWallpaperWorker()
        }
        requireActivity().recreate()
    }

    private fun openScreenTimeDigitalWellbeing() {
        if (prefs.screenTimeAppPackage.isNotBlank()) {
            launchApp(
                "Screen Time",
                prefs.screenTimeAppPackage,
                prefs.screenTimeAppClassName,
                prefs.screenTimeAppUser
            )
            return
        }
        val intent = Intent()
        try {
            intent.setClassName(
                Constants.DIGITAL_WELLBEING_PACKAGE_NAME,
                Constants.DIGITAL_WELLBEING_ACTIVITY
            )
            startActivity(intent)
        } catch (e: Exception) {
            e.printStackTrace()
            try {
                intent.setClassName(
                    Constants.DIGITAL_WELLBEING_SAMSUNG_PACKAGE_NAME,
                    Constants.DIGITAL_WELLBEING_SAMSUNG_ACTIVITY
                )
                startActivity(intent)
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    private fun showLongPressToast() = requireContext().showToast(getString(R.string.long_press_to_select_app))

    private fun textOnClick(view: View) = onClick(view)

    private fun textOnLongClick(view: View) = onLongClick(view)

    private fun getSwipeGestureListener(context: Context): View.OnTouchListener {
        return object : OnSwipeTouchListener(context) {
            override fun onSwipeLeft() {
                super.onSwipeLeft()
                openSwipeLeftApp()
            }

            override fun onSwipeRight() {
                super.onSwipeRight()
                openSwipeRightApp()
            }

            override fun onSwipeUp() {
                super.onSwipeUp()
                showAppList(Constants.FLAG_LAUNCH_APP)
            }

            override fun onSwipeDown() {
                super.onSwipeDown()
                expandNotificationDrawer(requireContext())
            }

            override fun onLongClick() {
                super.onLongClick()
                try {
                    findNavController().navigate(R.id.action_mainFragment_to_settingsFragment)
                    viewModel.firstOpen(false)
                } catch (e: Exception) {
                    e.printStackTrace()
                }
            }

            override fun onDoubleClick() {
                super.onDoubleClick()
                if (!prefs.lockModeOn) return
                lockPhone()
            }

            override fun onClick() {
                super.onClick()
                if (openSlot != 0) {
                    goBackOneLevel()
                    return
                }
                viewModel.checkForMessages.call()
            }
        }
    }

    private fun getViewSwipeTouchListener(context: Context, view: View): View.OnTouchListener {
        return object : ViewSwipeTouchListener(context, view) {
            override fun onSwipeLeft() {
                super.onSwipeLeft()
                openSwipeLeftApp()
            }

            override fun onSwipeRight() {
                super.onSwipeRight()
                openSwipeRightApp()
            }

            override fun onSwipeUp() {
                super.onSwipeUp()
                showAppList(Constants.FLAG_LAUNCH_APP)
            }

            override fun onSwipeDown() {
                super.onSwipeDown()
                expandNotificationDrawer(requireContext())
            }

            override fun onLongClick(view: View) {
                super.onLongClick(view)
                textOnLongClick(view)
            }

            override fun onClick(view: View) {
                super.onClick(view)
                textOnClick(view)
            }
        }
    }

    override fun onDestroyView() {
        backCallback.remove()
        alarmTicker?.cancel()
        alarmRefreshJob?.cancel()
        alarmCountdownViews.clear()
        alarmCountdownKey = null
        clearGroupTiles()
        super.onDestroyView()
        _binding = null
    }
}