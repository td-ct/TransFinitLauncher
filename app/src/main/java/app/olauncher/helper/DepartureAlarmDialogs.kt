package app.olauncher.helper

import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.animation.LinearInterpolator
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import app.olauncher.R
import app.olauncher.data.AlarmStatus
import app.olauncher.data.AlarmListGroup
import app.olauncher.data.BoardEntry
import app.olauncher.data.Constants
import app.olauncher.data.Prefs
import app.olauncher.data.WatchedDeparture
import app.olauncher.data.alarmListGroup
import app.olauncher.data.alarmStatusCacheMap
import app.olauncher.data.alarmStatusCacheJson
import app.olauncher.data.departureRemainingMinutes
import app.olauncher.data.automaticSourceForLine
import app.olauncher.data.displayTrainNumber
import app.olauncher.data.alarmTimeLabel
import app.olauncher.data.alarmLineLabel
import app.olauncher.data.parseHhMm
import app.olauncher.data.formatServiceTime
import app.olauncher.data.isDepartureInObservationWindow
import app.olauncher.data.isRailLine
import app.olauncher.data.kvgSourceForLine
import app.olauncher.data.todayCalendarDay
import app.olauncher.ui.widget.OutlinedTextView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.text.DateFormatSymbols
import java.util.Calendar
import java.util.Locale
import java.util.UUID

private val DAY_ORDER = listOf(
    Calendar.MONDAY, Calendar.TUESDAY, Calendar.WEDNESDAY, Calendar.THURSDAY,
    Calendar.FRIDAY, Calendar.SATURDAY, Calendar.SUNDAY,
)

private data class AlarmEntryRow(
    val item: WatchedDeparture,
    val view: OutlinedTextView,
)

internal enum class JourneyStopRole { NONE, ORIGIN, DESTINATION }

internal fun journeyStopRoles(
    stops: List<DepartureAlarmClient.TripStop>,
    departure: WatchedDeparture,
): List<JourneyStopRole> {
    fun findStation(name: String, lat: Double, lon: Double): Int {
        if (name.isBlank()) return -1
        val byName = stops.indexOfFirst { DepartureAlarmClient.sameStationName(it.name, name) }
        if (byName >= 0) return byName
        if (!lat.isFinite() || !lon.isFinite() || lat == 0.0 || lon == 0.0) return -1
        return stops.indexOfFirst {
            it.lat.isFinite() && it.lon.isFinite() && it.lat != 0.0 && it.lon != 0.0 &&
                DepartureAlarmClient.coordinateDistanceMeters(it.lat, it.lon, lat, lon) < 300.0
        }
    }
    val origin = findStation(departure.stopName, departure.lat, departure.lon)
    val destination = if (departure.destination.isNotBlank() &&
        (departure.destLat != 0.0 || departure.destLon != 0.0)
    ) {
        findStation(departure.destination, departure.destLat, departure.destLon)
    } else {
        -1
    }
    return stops.indices.map { index ->
        when (index) {
            origin -> JourneyStopRole.ORIGIN
            destination -> JourneyStopRole.DESTINATION
            else -> JourneyStopRole.NONE
        }
    }
}

internal fun journeyClockTime(value: String): String = formatServiceTime(value)

internal fun journeyStopTime(stop: DepartureAlarmClient.TripStop): String {
    val arrival = journeyClockTime(stop.arrival)
    val departure = journeyClockTime(stop.departure)
    val arrivalMinutes = parseHhMm(stop.arrival)
    val departureMinutes = parseHhMm(stop.departure)
    val sameClockTime = arrival == departure ||
        (arrivalMinutes != null && departureMinutes != null &&
            arrivalMinutes % 1440 == departureMinutes % 1440)
    return when {
        arrival.isNotEmpty() && departure.isNotEmpty() && !sameClockTime -> "$arrival – $departure"
        arrival.isNotEmpty() && departure.isNotEmpty() &&
            arrivalMinutes != null && departureMinutes != null &&
            arrivalMinutes > departureMinutes -> arrival
        departure.isNotEmpty() -> departure
        else -> arrival
    }
}

internal fun journeyDayParam(calendarDay: Int, now: Calendar): String {
    val date = now.clone() as Calendar
    val today = now.get(Calendar.DAY_OF_WEEK)
    date.add(Calendar.DAY_OF_YEAR, (calendarDay - today + 7) % 7)
    return "%04d%02d%02d".format(
        date.get(Calendar.YEAR),
        date.get(Calendar.MONTH) + 1,
        date.get(Calendar.DAY_OF_MONTH),
    )
}

internal fun journeyPassageMatches(
    passage: DepartureAlarmClient.Passage,
    departure: WatchedDeparture,
): Boolean = passage.time == departure.plannedTime &&
    normLine(passage.line) == normLine(departure.line) &&
    dirMatch(departure.direction, passage.direction) &&
    (departure.trainNumber.isBlank() ||
        displayTrainNumber(passage.trainNumber) == displayTrainNumber(departure.trainNumber)) &&
    (departure.routeNumber.isBlank() || passage.routeNumber.trim() == departure.routeNumber.trim())

internal fun stopSelectionNeedsClear(selectedName: String?, query: String): Boolean =
    selectedName != null && !query.trim().equals(selectedName.trim(), ignoreCase = true)

internal fun shouldRetryCatalogRequest(attempt: Int, error: String?): Boolean =
    attempt == 0 && !error.isNullOrBlank()

internal fun shouldLoadNightSupplement(
    line: String,
    direction: String,
    destinationSelected: Boolean,
    currentDay: Int,
    today: Int,
): Boolean = !destinationSelected && line.isNotBlank() && direction.isNotBlank() && currentDay == today

internal data class AlarmTimeChoice(
    val time: String,
    val trainNumber: String,
    val trip: String,
    val routeNumber: String = "",
) {
    val label: String
        get() {
            val base = alarmTimeLabel(time, trainNumber)
            val route = routeNumber.trim()
            return if (trainNumber.isBlank() && route.isNotEmpty()) "$base ($route)" else base
        }
}

internal data class AlarmRouteChoice(
    val line: String,
    val routeNumber: String,
    val trainNumbers: List<String>,
) {
    val label: String get() = alarmLineLabel(line, "", routeNumber)
}

internal fun alarmRouteNumbers(trainNumbers: List<String>): List<String> =
    trainNumbers.map(::displayTrainNumber)
        .filter { it.isNotBlank() }
        .distinct()
        .sortedWith(::compareLines)

internal fun alarmRouteChoices(
    passages: List<DepartureAlarmClient.Passage>,
): List<AlarmRouteChoice> = passages.groupBy { it.line to it.routeNumber }.map { (key, group) ->
    AlarmRouteChoice(
        line = key.first,
        routeNumber = key.second.trim(),
        trainNumbers = alarmRouteNumbers(group.map { it.trainNumber }),
    )
}.sortedWith { a, b -> compareLines(a.label, b.label) }

internal fun inferAlarmRouteNumber(
    passages: List<DepartureAlarmClient.Passage>,
    line: String,
    direction: String,
    time: String,
    trainNumber: String = "",
    routeNumber: String = "",
): String {
    val wantedTrainNumber = displayTrainNumber(trainNumber)
    val routes = passages.filter {
        normLine(it.line) == normLine(line) && dirMatch(direction, it.direction) && it.time == time &&
            (routeNumber.isBlank() || it.routeNumber.trim() == routeNumber.trim()) &&
            (wantedTrainNumber.isEmpty() || displayTrainNumber(it.trainNumber) == wantedTrainNumber)
    }.map { it.routeNumber.trim() }.filter { it.isNotEmpty() }.distinct()
    return routes.singleOrNull().orEmpty()
}

internal fun alarmRouteLabel(line: String, trainNumbers: List<String>, routeNumber: String = ""): String {
    val route = alarmLineLabel(line, "", routeNumber)
    val numbers = alarmRouteNumbers(trainNumbers)
    return if (numbers.isEmpty()) route else "$route (${numbers.joinToString(", ")})"
}

internal fun alarmRouteDetails(lines: List<Pair<String, List<String>>>): Map<Int, String> =
    lines.mapIndexedNotNull { index, (_, numbers) ->
        if (numbers.isEmpty()) null else index to "(${numbers.joinToString(", ")})"
    }.toMap()

internal fun toggleExpandedIndex(expanded: MutableSet<Int>, index: Int) {
    if (index in expanded) expanded.remove(index) else expanded.add(index)
}

internal fun alarmSourceOptions(regionalSource: String): List<Pair<String, Int>> {
    val options = mutableListOf<Pair<String, Int>>()
    when (regionalSource) {
        Constants.ALARM_SOURCE_KVG -> options.add(Constants.ALARM_SOURCE_KVG to R.string.alarm_source_kvg)
        Constants.ALARM_SOURCE_VBB -> options.add(Constants.ALARM_SOURCE_VBB to R.string.alarm_source_vbb)
    }
    options.add(Constants.ALARM_SOURCE_DELFI to R.string.alarm_source_delfi)
    options.add(Constants.ALARM_SOURCE_GTFSDE to R.string.alarm_source_gtfsde)
    options.add(Constants.ALARM_SOURCE_NAHSH to R.string.alarm_source_nahsh)
    return options
}

internal fun departureStopInfo(departure: WatchedDeparture): DepartureAlarmClient.StopInfo =
    DepartureAlarmClient.StopInfo(
        id = departure.stopId,
        name = departure.stopName,
        lat = departure.lat,
        lon = departure.lon,
    )

internal fun departureDestinationInfo(departure: WatchedDeparture): DepartureAlarmClient.StopInfo? {
    if (departure.destLat == 0.0 && departure.destLon == 0.0) return null
    return DepartureAlarmClient.StopInfo(
        id = "",
        name = departure.destination,
        lat = departure.destLat,
        lon = departure.destLon,
    )
}

internal fun editedTripId(
    original: WatchedDeparture?,
    day: Int,
    line: String,
    direction: String,
    plannedTime: String,
    passages: List<DepartureAlarmClient.Passage>,
    trainNumber: String? = null,
    routeNumber: String? = null,
): String {
    val selectedNumber = displayTrainNumber(trainNumber.orEmpty())
    val fromCatalog = passages.firstOrNull {
        normLine(it.line) == normLine(line) && dirMatch(direction, it.direction) && it.time == plannedTime &&
            (trainNumber == null || displayTrainNumber(it.trainNumber) == selectedNumber) &&
            (routeNumber.isNullOrBlank() || it.routeNumber.trim() == routeNumber.trim())
    }?.trip.orEmpty()
    if (fromCatalog.isNotBlank()) return fromCatalog
    if (original == null || day !in original.days || original.plannedTime != plannedTime ||
        normLine(original.line) != normLine(line) || original.direction != direction ||
        (!routeNumber.isNullOrBlank() && original.routeNumber.trim() != routeNumber.trim()) ||
        (trainNumber != null && (original.trainNumber.isNotBlank() || selectedNumber.isNotBlank()) &&
            displayTrainNumber(original.trainNumber) != selectedNumber)
    ) return ""
    return original.tripId
}

internal fun upsertWatchedDepartures(
    current: List<WatchedDeparture>,
    replacement: List<WatchedDeparture>,
    existingId: String?,
): List<WatchedDeparture> {
    if (existingId == null) return current + replacement
    val index = current.indexOfFirst { it.id == existingId }
    if (index < 0) return current + replacement
    return current.toMutableList().apply {
        removeAt(index)
        addAll(index, replacement)
    }
}

fun Fragment.showDepartureAlarmDialog() {
    val prefs = Prefs(requireContext())
    val appContext = requireContext().applicationContext
    var dialog: OlDialog? = null
    val watched = prefs.getWatchedDepartures()
    val nowCal = Calendar.getInstance()
    val nowDay = nowCal.get(Calendar.DAY_OF_WEEK)
    val nowMin = nowCal.get(Calendar.HOUR_OF_DAY) * 60 + nowCal.get(Calendar.MINUTE)
    val entryRows = mutableListOf<AlarmEntryRow>()
    val refreshJobs = mutableMapOf<String, Job>()
    val refreshAnimators = mutableMapOf<String, ObjectAnimator>()

    fun listSortKey(item: WatchedDeparture): Long {
        val keys = departureRemainingMinutes(item, nowDay, nowMin)
        if (keys.isEmpty()) return Long.MAX_VALUE
        return keys.minOf { remaining ->
            when {
                remaining >= 0 -> remaining.toLong()
                remaining >= -Constants.ALARM_LIST_GRACE_MINUTES -> remaining.toLong()
                else -> (remaining + 7L * 1440).toLong()
            }
        }
    }

    fun statusFor(item: WatchedDeparture): AlarmStatus =
        alarmStatusCacheMap(prefs.alarmStatusCache)[item.id] ?: AlarmStatus.NONE

    fun inObservationWindow(item: WatchedDeparture): Boolean {
        val now = Calendar.getInstance()
        return isDepartureInObservationWindow(
            item,
            now.get(Calendar.DAY_OF_WEEK),
            now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE),
            prefs.alarmHorizonMinutes,
        )
    }

    fun renderEntry(row: AlarmEntryRow) {
        val item = row.item
        val status = statusFor(item)
        val active = inObservationWindow(item)
        val statusLabel = if (active) {
            when (status) {
                AlarmStatus.ON_TIME -> R.string.alarm_status_on_time
                AlarmStatus.MINOR -> R.string.alarm_status_minor
                AlarmStatus.SEVERE -> R.string.alarm_status_severe
                AlarmStatus.NONE -> R.string.alarm_status_unknown
            }
        } else {
            0
        }
        row.view.text = buildString {
            val days = DAY_ORDER.filter { item.days.contains(it) }
                .joinToString(" ") { dayLabel(it) }
            append(days)
            append(" ").append(formatServiceTime(item.plannedTime))
            append(" · ").append(item.stopName)
            if (item.direction.isNotBlank()) append(" → ").append(item.direction)
            append(" · ").append(item.displayLine)
            if (statusLabel != 0) {
                append(" · ")
                append(row.view.context.getString(statusLabel))
            }
        }
        val entryColor = colorForAlarmEntry(status, active)
        row.view.setTextColor(entryColor)
        row.view.textOutline = darkOutlineForColor(
            entryColor,
            row.view.resources.displayMetrics.density,
        )
    }

    fun refreshEntry(row: AlarmEntryRow, arrow: ImageView) {
        if (refreshJobs[row.item.id]?.isActive == true) return
        refreshAnimators.remove(row.item.id)?.cancel()
        arrow.rotation = 0f
        arrow.pivotX = arrow.width / 2f
        arrow.pivotY = arrow.height / 2f
        val animator = ObjectAnimator.ofFloat(arrow, View.ROTATION, 0f, 360f).apply {
            duration = 1000L
            repeatCount = ValueAnimator.INFINITE
            interpolator = LinearInterpolator()
        }
        refreshAnimators[row.item.id] = animator
        animator.start()
        refreshJobs[row.item.id] = lifecycleScope.launch(Dispatchers.IO) {
            try {
                DepartureAlarmClient.refreshStatuses(appContext, row.item.id)
                scheduleNextAlarmRefresh(appContext)
            } finally {
                launch(Dispatchers.Main) {
                    animator.cancel()
                    arrow.rotation = 0f
                    refreshAnimators.remove(row.item.id)
                    refreshJobs.remove(row.item.id)
                    if (dialog?.isShowing == true) renderEntry(row)
                }
            }
        }
    }

    fun addEntry(container: LinearLayout, item: WatchedDeparture) {
        val context = container.context
        val row = AlarmEntryRow(item, OutlinedTextView(context))
        val entryView = row.view
        entryView.apply {
            layoutParams = LinearLayout.LayoutParams(
                0,
                LinearLayout.LayoutParams.WRAP_CONTENT,
                1f,
            )
            setPadding(12.dpToPx(), 8.dpToPx(), 12.dpToPx(), 8.dpToPx())
            setOnClickListener {
                showTripJourneyDialog(item)
            }
            setOnLongClickListener {
                dialog?.dismiss()
                showAddDepartureDialog(item)
                true
            }
        }
        val refreshView = ImageView(context)
        refreshView.apply {
            setImageResource(R.drawable.ic_refresh)
            imageTintList = android.content.res.ColorStateList.valueOf(
                context.menuTextColor(Prefs(context).textStyle(context))
            )
            contentDescription = context.getString(R.string.alarm_refresh)
            layoutParams = LinearLayout.LayoutParams(48.dpToPx(), 48.dpToPx())
            setPadding(12.dpToPx(), 12.dpToPx(), 12.dpToPx(), 12.dpToPx())
            setOnClickListener { refreshEntry(row, refreshView) }
        }
        entryRows += row
        renderEntry(row)
        container.addView(LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.CENTER_VERTICAL
            addView(entryView)
            addView(refreshView)
        })
    }

    fun addDivider(container: LinearLayout) {
        container.addView(View(container.context).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                1.dpToPx(),
            ).apply {
                topMargin = 4.dpToPx()
                bottomMargin = 4.dpToPx()
            }
            setBackgroundColor(Color.GRAY)
        })
    }

    dialog = requireContext().createDialog(
        title = R.string.alarm_dialog_title,
        action = R.string.alarm_add,
        content = { container ->
            LinearLayout(container.context).apply {
                orientation = LinearLayout.VERTICAL
                if (watched.isEmpty()) {
                    addView(OutlinedTextView(context).apply { setText(R.string.alarm_empty) })
                }
                val groups = watched.groupBy {
                    alarmListGroup(it, nowDay, nowMin, prefs.alarmHorizonMinutes)
                }
                for (group in listOf(
                    AlarmListGroup.UPCOMING,
                    AlarmListGroup.TRACKING,
                    AlarmListGroup.OTHER,
                )) {
                    val items = groups[group].orEmpty().sortedBy { listSortKey(it) }
                    if (items.isEmpty()) continue
                    items.forEach { addEntry(this, it) }
                    if (group != AlarmListGroup.OTHER) addDivider(this)
                }
                restyle(this)
            }
        },
        onAction = { showAddDepartureDialog() },
    )
    dialog?.setOnDismissListener {
        refreshJobs.values.forEach { it.cancel() }
        refreshAnimators.values.forEach { it.cancel() }
    }
    val shownDialog = dialog
    shownDialog?.showRespectingStatusBar()
    shownDialog?.window?.decorView?.post {
        if (shownDialog?.isShowing == true) entryRows.forEach(::renderEntry)
    }
}

private fun Fragment.showTripJourneyDialog(item: WatchedDeparture) {
    val context = requireContext()
    val content = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
    val stationViews = mutableListOf<Pair<OutlinedTextView, JourneyStopRole>>()
    content.addView(OutlinedTextView(context).apply {
        setText(R.string.alarm_loading)
        setPadding(12.dpToPx(), 8.dpToPx(), 12.dpToPx(), 8.dpToPx())
    })
    val journeyDialog = context.createDialog(
        title = R.string.alarm_journey,
        action = R.string.close,
        messageText = "${formatServiceTime(item.plannedTime)} · ${item.stopName} · ${item.displayLine}",
        content = { content },
    )
    journeyDialog.showRespectingStatusBar()
    suspend fun loadStops(): List<DepartureAlarmClient.TripStop> {
        if (item.tripId.isNotBlank()) {
            val direct = DepartureAlarmClient.fetchTripStops(item.tripId)
            if (direct.isNotEmpty()) return direct
        }
        val calendar = Calendar.getInstance()
        val catalog = DepartureAlarmClient.fetchStopCatalog(
            item.lat,
            item.lon,
            days = 7,
            lines = listOf(item.line),
        )
        val trip = item.days.asSequence()
            .map { journeyDayParam(it, calendar) }
            .mapNotNull { day ->
                catalog.days[day]?.firstOrNull { journeyPassageMatches(it, item) }
            }
            .firstOrNull()?.trip.orEmpty()
        return DepartureAlarmClient.fetchTripStops(trip)
    }
    val job = lifecycleScope.launch(Dispatchers.IO) {
        val stops = loadStops()
        launch(Dispatchers.Main) {
            if (!journeyDialog.isShowing) return@launch
            content.removeAllViews()
            stationViews.clear()
            if (stops.isEmpty()) {
                content.addView(OutlinedTextView(context).apply {
                    setText(R.string.alarm_journey_unavailable)
                    setPadding(12.dpToPx(), 8.dpToPx(), 12.dpToPx(), 8.dpToPx())
                })
                restyle(content)
                return@launch
            }
            val roles = journeyStopRoles(stops, item)
            stops.forEachIndexed { index, stop ->
                val role = roles[index]
                val row = LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = android.view.Gravity.CENTER_VERTICAL
                }
                val time = journeyStopTime(stop)
                if (time.isNotBlank()) {
                    row.addView(OutlinedTextView(context).apply {
                        text = time
                        minWidth = 76.dpToPx()
                        setPadding(12.dpToPx(), 8.dpToPx(), 8.dpToPx(), 8.dpToPx())
                    })
                }
                val stationView = OutlinedTextView(context).apply {
                    text = stop.name
                    layoutParams = LinearLayout.LayoutParams(
                        0,
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        1f,
                    )
                    setPadding(8.dpToPx(), 8.dpToPx(), 12.dpToPx(), 8.dpToPx())
                    paintFlags = paintFlags or Paint.UNDERLINE_TEXT_FLAG
                    contentDescription = context.getString(R.string.alarm_navigate_to_station, stop.name)
                    setOnClickListener {
                        context.openStationNavigation(stop.name, stop.lat, stop.lon)
                    }
                }
                stationViews += stationView to role
                row.addView(stationView)
                content.addView(row)
            }
            restyle(content)
            stationViews.forEach { (view, role) ->
                val color = when (role) {
                    JourneyStopRole.ORIGIN -> Color.GREEN
                    JourneyStopRole.DESTINATION -> 0xFFFFC107.toInt()
                    JourneyStopRole.NONE -> null
                }
                if (color != null) {
                    view.setTextColor(color)
                    view.textOutline = darkOutlineForColor(color, resources.displayMetrics.density)
                    view.setTypeface(view.typeface, Typeface.BOLD)
                }
            }
        }
    }
    journeyDialog.setOnDismissListener { job.cancel() }
}

private class StopSearchField(
    private val fragment: Fragment,
    hint: Int,
    private val onSelected: (DepartureAlarmClient.StopInfo) -> Unit,
    private val onCleared: () -> Unit,
) {
    private val context = fragment.requireContext()
    private var pickingStop = false
    private var searchJob: Job? = null
    private var serverQuery = ""
    private var allServerMatches: List<DepartureAlarmClient.StopInfo> = emptyList()
    private val searchHandler = Handler(Looper.getMainLooper())
    private var serverRunnable: Runnable? = null

    var selectedStop: DepartureAlarmClient.StopInfo? = null
        private set

    private val stopListContainer = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
    private val stopListScroll = ScrollView(context).apply {
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, 180.dpToPx()
        )
        addView(stopListContainer)
        visibility = View.GONE
    }
    private val stopListHeader = OutlinedTextView(context).apply {
        setPadding(12.dpToPx(), 8.dpToPx(), 12.dpToPx(), 8.dpToPx())
        setOnClickListener {
            stopListScroll.visibility =
                if (stopListScroll.visibility == View.VISIBLE) View.GONE else View.VISIBLE
        }
    }
    private val searchSpinner = ProgressBar(context).apply {
        visibility = View.GONE
        layoutParams = LinearLayout.LayoutParams(24.dpToPx(), 24.dpToPx()).apply {
            marginStart = 8.dpToPx()
        }
        indeterminateTintList = android.content.res.ColorStateList.valueOf(
            context.menuTextColor(Prefs(context).textStyle(context))
        )
    }
    private val stopSearch = EditText(context).apply {
        setHint(hint)
        setSingleLine()
        imeOptions = EditorInfo.IME_ACTION_SEARCH
        setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                serverRunnable?.let { searchHandler.removeCallbacks(it) }
                launchServerSearch()
                true
            } else false
        }
        addTextChangedListener(object : TextWatcher {
            override fun afterTextChanged(s: Editable?) {
                if (pickingStop) {
                    pickingStop = false
                    return
                }
                val query = s?.toString()?.trim().orEmpty()
                val selected = selectedStop
                if (selected != null && stopSelectionNeedsClear(selected.name, query)) {
                    selectedStop = null
                    onCleared()
                }
                serverRunnable?.let { searchHandler.removeCallbacks(it) }
                serverRunnable = null
                if (query.length < 3) {
                    searchJob?.cancel()
                    allServerMatches = emptyList()
                    serverQuery = ""
                    searchSpinner.visibility = View.GONE
                    stopListContainer.removeAllViews()
                    stopListScroll.visibility = View.GONE
                    stopListHeader.text = ""
                    return
                }
                renderStopList(filterLocal(query))
                val needServer = serverQuery.isEmpty() ||
                    !query.startsWith(serverQuery, ignoreCase = true)
                if (needServer) {
                    searchSpinner.visibility = View.VISIBLE
                    serverRunnable = Runnable { launchServerSearch() }
                    searchHandler.postDelayed(serverRunnable!!, 1500)
                }
            }

            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
        })
    }

    val root = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        addView(LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.CENTER_VERTICAL
            addView(stopSearch.apply {
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            })
            addView(OutlinedTextView(context).apply {
                text = "\u2715"
                setPadding(12.dpToPx(), 8.dpToPx(), 12.dpToPx(), 8.dpToPx())
                setOnClickListener { clear() }
            })
        })
        addView(LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.CENTER_VERTICAL
            addView(stopListHeader.apply {
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            })
            addView(searchSpinner)
        })
        addView(stopListScroll)
    }

    private fun currentQuery(): String = stopSearch.text.toString().trim()

    private fun filterLocal(query: String) = allServerMatches.filter {
        it.name.contains(query, ignoreCase = true)
    }

    private fun renderStopList(matches: List<DepartureAlarmClient.StopInfo>) {
        stopListContainer.removeAllViews()
        matches.forEach { match ->
            val selected = selectedStop?.id == match.id && selectedStop?.name == match.name
            stopListContainer.addView(OutlinedTextView(context).apply {
                text = (if (selected) "\u2713 " else "") + match.name
                alpha = if (selected) 1f else 0.7f
                setPadding(12.dpToPx(), 6.dpToPx(), 12.dpToPx(), 6.dpToPx())
                setOnClickListener {
                    selectedStop = match
                    pickingStop = true
                    stopSearch.setText(match.name)
                    pickingStop = false
                    renderStopList(allServerMatches)
                    stopListScroll.visibility = View.GONE
                    stopListHeader.text = match.name
                    onSelected(match)
                }
            })
        }
        stopListHeader.text = matches.size.toString() + " " + context.getString(R.string.alarm_stop)
        stopListScroll.visibility = if (matches.isEmpty()) View.GONE else View.VISIBLE
        fragment.restyle(stopListContainer)
        fragment.restyle(stopListHeader)
    }

    private fun launchServerSearch() {
        val query = currentQuery()
        if (query.length < 3) return
        serverQuery = query
        searchJob?.cancel()
        searchSpinner.visibility = View.VISIBLE
        searchJob = fragment.lifecycleScope.launch(Dispatchers.IO) {
            val local = DepartureAlarmClient.searchStopsLocal(context, query)
            launch(Dispatchers.Main) {
                if (!isActive) return@launch
                allServerMatches = local
                renderStopList(filterLocal(currentQuery()))
            }
            val matches = DepartureAlarmClient.searchStopsOnline(context, query)
            launch(Dispatchers.Main) {
                if (!isActive) return@launch
                searchSpinner.visibility = View.GONE
                allServerMatches = matches
                renderStopList(filterLocal(currentQuery()))
            }
        }
    }

    fun setInitialStop(selected: DepartureAlarmClient.StopInfo) {
        selectedStop = selected
        pickingStop = true
        stopSearch.setText(selected.name)
        pickingStop = false
        stopListHeader.text = selected.name
    }

    fun clear() {
        pickingStop = true
        searchJob?.cancel()
        serverRunnable?.let { searchHandler.removeCallbacks(it) }
        serverRunnable = null
        serverQuery = ""
        allServerMatches = emptyList()
        selectedStop = null
        searchSpinner.visibility = View.GONE
        stopSearch.setText("")
        pickingStop = false
        stopListContainer.removeAllViews()
        stopListScroll.visibility = View.GONE
        stopListHeader.text = ""
        onCleared()
    }

    fun cancel() {
        searchJob?.cancel()
        serverRunnable?.let { searchHandler.removeCallbacks(it) }
        serverRunnable = null
    }
}

private fun Fragment.showAddDepartureDialog(existing: WatchedDeparture? = null) {
    val prefs = Prefs(requireContext())
    var source = existing?.source ?: Constants.ALARM_SOURCE_DELFI
    var sourceManuallySelected = existing != null
    var sourceJob: Job? = null
    var stop: DepartureAlarmClient.StopInfo? = existing?.let(::departureStopInfo)
    var routeLine: String = existing?.line.orEmpty()
    var line: String = existing?.line.orEmpty()
    var routeNumber: String = existing?.routeNumber.orEmpty()
    var direction: String = existing?.direction.orEmpty()
    val dayTimes = mutableMapOf<Int, String>().apply {
        if (existing != null) existing.days.forEach { put(it, existing.plannedTime) }
    }
    val dayTrainNumbers = mutableMapOf<Int, String>().apply {
        if (existing != null) existing.days.forEach { put(it, existing.trainNumber) }
    }
    val dayRouteNumbers = mutableMapOf<Int, String>().apply {
        if (existing != null) existing.days.forEach { put(it, existing.routeNumber) }
    }
    var currentDay: Int = existing?.days?.firstOrNull() ?: Calendar.getInstance().get(Calendar.DAY_OF_WEEK)
    val selectedDays = mutableSetOf<Int>().apply {
        if (existing != null) addAll(existing.days)
    }
    var framedDay: Int? = if (existing == null) null else currentDay
    val dayPassageCache = mutableMapOf<String, List<DepartureAlarmClient.Passage>>()
    lateinit var sourceRow: OutlinedTextView
    lateinit var lineRow: OutlinedTextView
    lateinit var directionRow: OutlinedTextView
    var destinationStop: DepartureAlarmClient.StopInfo? = existing?.let(::departureDestinationInfo)
    var destination = destinationStop?.name.orEmpty()
    var destLat = destinationStop?.lat ?: 0.0
    var destLon = destinationStop?.lon ?: 0.0
    var daysHeader: OutlinedTextView? = null
    var catalogJob: Job? = null
    var catalogRetryJob: Job? = null
    var nightJob: Job? = null
    var boardLoading = false
    var lineSpinner: ProgressBar? = null
    var directionSpinner: ProgressBar? = null
    var refreshDaysHook: (() -> Unit)? = null
    var lastPickedTime: String? = existing?.plannedTime
    var platformLabel: OutlinedTextView? = null
    val dialogScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    var departureCatalogStationId: String? = existing?.stopId
    var departureCatalog: Map<String, List<DepartureAlarmClient.Passage>> = emptyMap()
    var departureCatalogComplete = false
    val nightLoadedDays = mutableSetOf<String>()
    var onDayLoaded: (() -> Unit)? = null

    fun sourceLabelRes(s: String): Int = when (s) {
        Constants.ALARM_SOURCE_KVG -> R.string.alarm_source_kvg
        Constants.ALARM_SOURCE_VBB -> R.string.alarm_source_vbb
        Constants.ALARM_SOURCE_DELFI -> R.string.alarm_source_delfi
        Constants.ALARM_SOURCE_NAHSH -> R.string.alarm_source_nahsh
        Constants.ALARM_SOURCE_GTFSDE -> R.string.alarm_source_gtfsde
        else -> R.string.alarm_source_delfi
    }

    fun setSource(value: String) {
        source = value
        sourceRow.setText(sourceLabelRes(source))
    }

    fun applyAutomaticSource() {
        sourceJob?.cancel()
        if (sourceManuallySelected) return
        val selected = stop ?: return
        val selectedLine = routeLine.ifBlank { line }
        if (selectedLine.isBlank()) return
        val regional = DepartureAlarmClient.regionSourceFor(selected.lat, selected.lon, selected.id)
        if (isRailLine(selectedLine) || regional != Constants.ALARM_SOURCE_KVG) {
            setSource(automaticSourceForLine(selectedLine, regional))
            return
        }
        val fallbackSource = source
        val stationId = selected.id
        setSource(Constants.ALARM_SOURCE_KVG)
        sourceJob = dialogScope.launch(Dispatchers.IO) {
            val routes = DepartureAlarmClient.fetchKvgRegionalLines(
                selected.lat,
                selected.lon,
                selected.id,
            )
            val automatic = routes?.let { kvgSourceForLine(selectedLine, it) } ?: fallbackSource
            launch(Dispatchers.Main) {
                if (!sourceManuallySelected && stop?.id == stationId && routeLine.ifBlank { line } == selectedLine) {
                    setSource(automatic)
                }
            }
        }
    }

    fun dayParam(calendarDay: Int): String {
        val calendar = Calendar.getInstance()
        val today = calendar.get(Calendar.DAY_OF_WEEK)
        calendar.add(Calendar.DAY_OF_YEAR, (calendarDay - today + 7) % 7)
        return "%04d%02d%02d".format(
            calendar.get(Calendar.YEAR), calendar.get(Calendar.MONTH) + 1, calendar.get(Calendar.DAY_OF_MONTH)
        )
    }

    if (existing != null) {
        existing.days.forEach { day ->
            dayPassageCache[dayParam(day)] = listOf(
                DepartureAlarmClient.Passage(
                    line = routeLine,
                    direction = direction,
                    time = existing.plannedTime,
                    trip = existing.tripId,
                    trainNumber = existing.trainNumber,
                    routeNumber = existing.routeNumber,
                ),
            )
        }
        departureCatalog = dayPassageCache.toMap()
    }

    fun pickerRow(label: Int): OutlinedTextView =
        OutlinedTextView(requireContext()).apply {
            setText(label)
            setPadding(12.dpToPx(), 8.dpToPx(), 12.dpToPx(), 8.dpToPx())
        }

    fun allPassages(): List<DepartureAlarmClient.Passage> =
        dayPassageCache.values.flatten().distinct()

    fun refreshLineRows() {
        val lineCount = allPassages().map { it.line }.distinct().size
        if (line.isEmpty())
            lineRow.setText(getString(R.string.alarm_line) + if (boardLoading || lineCount == 0) "" else " ($lineCount)")
        if (direction.isEmpty()) {
            val dirCount = if (line.isBlank()) 0 else allPassages()
                .filter {
                    normLine(it.line) == normLine(line) &&
                        (routeNumber.isBlank() || it.routeNumber == routeNumber)
                }.map { it.direction }.distinct().size
            directionRow.setText(getString(R.string.alarm_direction) +
                if (boardLoading || line.isBlank() || dirCount == 0) "" else " ($dirCount)")
        }
        daysHeader?.text = getString(R.string.alarm_days)
    }

    fun resetDestinationLoad() {
        sourceJob?.cancel()
        catalogJob?.cancel()
        catalogRetryJob?.cancel()
        nightJob?.cancel()
        routeLine = ""
        line = ""
        routeNumber = ""
        direction = ""
        dayTimes.clear()
        dayTrainNumbers.clear()
        dayRouteNumbers.clear()
        selectedDays.clear()
        dayPassageCache.clear()
        nightLoadedDays.clear()
        boardLoading = true
        lineSpinner?.visibility = View.VISIBLE
        directionSpinner?.visibility = View.VISIBLE
        refreshDaysHook?.invoke()
        refreshLineRows()
    }

    fun resetConnectionLoad() {
        departureCatalogStationId = null
        departureCatalog = emptyMap()
        departureCatalogComplete = false
        resetDestinationLoad()
    }

    fun applyCatalog(catalog: Map<String, List<DepartureAlarmClient.Passage>>) {
        dayPassageCache.clear()
        catalog.forEach { (day, passages) -> dayPassageCache[day] = passages }
        if (line.isNotBlank()) {
            existing?.days?.forEach { day ->
                if (dayRouteNumbers[day].isNullOrBlank()) {
                    val inferred = inferAlarmRouteNumber(
                        dayPassageCache[dayParam(day)].orEmpty(),
                        line,
                        direction,
                        dayTimes[day].orEmpty(),
                        dayTrainNumbers[day].orEmpty(),
                        routeNumber,
                    )
                    if (inferred.isNotEmpty()) dayRouteNumbers[day] = inferred
                }
            }
            if (routeNumber.isBlank()) {
                val resolvedRoutes = existing?.days.orEmpty().mapNotNull { day ->
                    dayRouteNumbers[day]?.trim()?.takeIf { it.isNotEmpty() }
                }.distinct()
                if (resolvedRoutes.size == 1) routeNumber = resolvedRoutes.single()
            }
            val displayedRoute = routeNumber.ifBlank { dayRouteNumbers[currentDay].orEmpty() }
            lineRow.setText(alarmLineLabel(line, "", displayedRoute))
        }
        boardLoading = false
        lineSpinner?.visibility = View.GONE
        directionSpinner?.visibility = View.GONE
        refreshLineRows()
        onDayLoaded?.invoke()
    }

    fun loadNightPassages(day: Int) {
        if (day != Calendar.getInstance().get(Calendar.DAY_OF_WEEK)) return
        val selected = stop ?: return
        val key = dayParam(day)
        if (!nightLoadedDays.add(key)) return
        nightJob?.cancel()
        nightJob = dialogScope.launch(Dispatchers.IO) {
            val result = DepartureAlarmClient.fetchPreviousNightDepartures(
                selected.lat,
                selected.lon,
                key,
                selected.allPoints() + selected.pointNrs.values,
            )
            val error = DepartureAlarmClient.lastBoardError
            launch(Dispatchers.Main) {
                if (result.isNotEmpty()) {
                    val merged = (dayPassageCache[key].orEmpty() + result).distinct()
                    dayPassageCache[key] = merged
                    if (destinationStop == null && departureCatalogStationId == selected.id) {
                        departureCatalog = departureCatalog + (key to merged)
                    }
                } else {
                    nightLoadedDays.remove(key)
                    if (error != null) {
                        requireContext().showToast(getString(R.string.alarm_load_failed, error))
                    }
                }
                onDayLoaded?.invoke()
            }
        }
    }

    fun supplementNightIfNeeded() {
        val today = Calendar.getInstance().get(Calendar.DAY_OF_WEEK)
        if (shouldLoadNightSupplement(
                line,
                direction,
                destinationStop != null,
                currentDay,
                today,
            )
        ) {
            loadNightPassages(today)
        }
    }

    data class CatalogStation(
        val stop: DepartureAlarmClient.StopInfo,
        val nrs: List<Long>,
        val names: Map<Long, String>,
        val pointNrs: Map<Long, Pair<Double, Double>>,
        val centers: List<Pair<Double, Double>>,
    )

    suspend fun resolveCatalogStation(selected: DepartureAlarmClient.StopInfo): CatalogStation {
        val nrs = (selected.platformNrs + selected.stopNr +
            sequenceOf(selected.id.toLongOrNull() ?: 0)).filter { it > 0 }.distinct()
        val names = (selected.platformNames.entries.map { e -> e.key to e.value } +
            listOfNotNull(selected.stopNr.takeIf { it > 0 }?.let { it to selected.name }))
            .toMap()
        val pointNrs = selected.pointNrs
        val kvgLabels = try {
            DepartureAlarmClient.kvgPlatformLabels(selected.lat, selected.lon, pointNrs)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) { emptyMap() }
        return CatalogStation(
            stop = selected,
            nrs = nrs,
            names = names + kvgLabels,
            pointNrs = pointNrs,
            centers = emptyList(),
        )
    }

    suspend fun fetchCatalog(
        station: CatalogStation,
        days: Int,
        lines: List<String>,
        destination: Pair<Double, Double>?,
    ): DepartureAlarmClient.CatalogResult = DepartureAlarmClient.fetchStopCatalog(
        lat = station.stop.lat,
        lon = station.stop.lon,
        stopNr = station.stop.stopNr,
        platformNrs = station.nrs,
        days = days,
        platformNames = station.names,
        pointNrs = station.pointNrs,
        stationCenters = station.centers,
        destination = destination,
        lines = lines,
    )

    fun loadAllDays(attempt: Int = 0) {
        val selected = stop ?: return
        val directDestination = destinationStop
        fun fail(error: String) {
            if (shouldRetryCatalogRequest(attempt, error)) {
                catalogRetryJob?.cancel()
                catalogRetryJob = dialogScope.launch {
                    delay(2000)
                    loadAllDays(attempt + 1)
                }
            } else {
                boardLoading = false
                lineSpinner?.visibility = View.GONE
                directionSpinner?.visibility = View.GONE
                refreshLineRows()
                requireContext().showToast(getString(R.string.alarm_load_failed, error))
            }
        }
        catalogJob?.cancel()
        catalogJob = dialogScope.launch(Dispatchers.IO) {
          try {
            val departureStation = resolveCatalogStation(selected)
            val departureResult = fetchCatalog(
                departureStation,
                7,
                emptyList(),
                directDestination?.let { it.lat to it.lon },
            )
            var error = departureResult.error
            var catalog = departureResult.days
            if (error == null && directDestination != null &&
                !departureResult.destinationFiltered && catalog.values.any { it.isNotEmpty() }
            ) {
                val destinationStation = resolveCatalogStation(directDestination)
                val destinationResult = fetchCatalog(
                    destinationStation,
                    7,
                    DepartureAlarmClient.catalogLineFilter(catalog),
                    null,
                )
                error = destinationResult.error
                if (error == null) {
                    catalog = DepartureAlarmClient.directPassagesToDestination(
                        catalog,
                        destinationResult.days,
                    )
                }
            }
            val requestError = error
            val resultCatalog = catalog
            launch(Dispatchers.Main) {
                if (requestError != null) {
                    fail(requestError)
                    return@launch
                }
                if (directDestination == null) {
                    departureCatalogStationId = selected.id
                    departureCatalog = resultCatalog
                    departureCatalogComplete = true
                }
                applyCatalog(resultCatalog)
                supplementNightIfNeeded()
                if (resultCatalog.values.all { it.isEmpty() }) {
                    requireContext().showToast(R.string.alarm_no_results)
                }
            }
          } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
          } catch (e: Exception) {
            launch(Dispatchers.Main) { fail(e.message ?: "error") }
          }
        }
    }

    fun sourceOptions(): List<Pair<String, Int>> {
        val sel = stop
        val regional = sel?.let { DepartureAlarmClient.regionSourceFor(it.lat, it.lon, it.id) }.orEmpty()
        return alarmSourceOptions(regional)
    }

    fun defaultSourceFor(sel: DepartureAlarmClient.StopInfo?): String =
        sel?.let { DepartureAlarmClient.regionSourceFor(it.lat, it.lon, it.id) }.orEmpty()
            .ifEmpty { Constants.ALARM_SOURCE_DELFI }

    fun timesForDay(day: Int): List<AlarmTimeChoice> = timeChoicesForDay(
        dayPassageCache[dayParam(day)].orEmpty(),
        line,
        direction,
        routeNumber,
    )

    fun setDayChoice(day: Int, choice: AlarmTimeChoice?) {
        if (choice == null) {
            dayTimes.remove(day)
            dayTrainNumbers.remove(day)
            dayRouteNumbers.remove(day)
        } else {
            dayTimes[day] = choice.time
            dayTrainNumbers[day] = choice.trainNumber
            dayRouteNumbers[day] = choice.routeNumber
        }
    }

    fun selectedChoiceIndex(choices: List<AlarmTimeChoice>, day: Int): Int {
        val time = dayTimes[day].orEmpty()
        val number = displayTrainNumber(dayTrainNumbers[day].orEmpty())
        val selectedRouteNumber = dayRouteNumbers[day].orEmpty()
        return choices.indexOfFirst {
            it.time == time && displayTrainNumber(it.trainNumber) == number &&
                (selectedRouteNumber.isBlank() || it.routeNumber == selectedRouteNumber)
        }
    }

    fun showPicker(anchor: View, items: List<String>, onPick: (Int) -> Unit) {
        if (items.isEmpty()) {
            requireContext().showToast(R.string.alarm_no_results)
            return
        }
        anchor.showPopupMenu(
            configure = { menu -> items.forEachIndexed { index, label -> menu.add(0, index, index, label) } },
        ) { item -> onPick(item.itemId); true }
    }

    fun showListDialog(
        title: Int,
        items: List<String>,
        details: Map<Int, String> = emptyMap(),
        onPick: (Int) -> Unit,
    ): OlDialog? {
        if (items.isEmpty()) {
            requireContext().showToast(R.string.alarm_no_results)
            return null
        }
        var listDialog: OlDialog? = null
        listDialog = requireContext().createDialog(
            title = title,
            action = R.string.close,
            content = { container ->
                LinearLayout(container.context).apply {
                    orientation = LinearLayout.VERTICAL
                    val listContainer = LinearLayout(context).apply {
                        orientation = LinearLayout.VERTICAL
                    }
                    val expandedIndices = mutableSetOf<Int>()
                    val filter = EditText(context).apply {
                        hint = getString(R.string.alarm_filter_hint)
                        inputType = InputType.TYPE_CLASS_TEXT
                        setSingleLine()
                        setPadding(12.dpToPx(), 8.dpToPx(), 12.dpToPx(), 8.dpToPx())
                    }
                    fun rebuild() {
                        listContainer.removeAllViews()
                        val matches = filterItemIndices(items, filter.text.toString())
                        matches.take(100).forEach { index ->
                            val itemView = LinearLayout(context).apply {
                                orientation = LinearLayout.VERTICAL
                            }
                            val row = LinearLayout(context).apply {
                                orientation = LinearLayout.HORIZONTAL
                                gravity = android.view.Gravity.CENTER_VERTICAL
                            }
                            row.addView(OutlinedTextView(context).apply {
                                text = items[index]
                                layoutParams = LinearLayout.LayoutParams(
                                    0,
                                    LinearLayout.LayoutParams.WRAP_CONTENT,
                                    1f,
                                )
                                setPadding(12.dpToPx(), 8.dpToPx(), 12.dpToPx(), 8.dpToPx())
                                setOnClickListener {
                                    onPick(index)
                                    listDialog?.dismiss()
                                }
                            })
                            val detail = details[index]
                            if (detail != null) {
                                row.addView(OutlinedTextView(context).apply {
                                    text = if (index in expandedIndices) "▾" else "▸"
                                    setPadding(12.dpToPx(), 8.dpToPx(), 12.dpToPx(), 8.dpToPx())
                                    setOnClickListener {
                                        toggleExpandedIndex(expandedIndices, index)
                                        rebuild()
                                    }
                                })
                            }
                            itemView.addView(row)
                            if (detail != null && index in expandedIndices) {
                                itemView.addView(OutlinedTextView(context).apply {
                                    text = detail
                                    setPadding(36.dpToPx(), 0, 12.dpToPx(), 8.dpToPx())
                                })
                            }
                            listContainer.addView(itemView)
                        }
                        if (matches.size > 100) {
                            listContainer.addView(OutlinedTextView(context).apply {
                                text = getString(R.string.alarm_list_more, matches.size - 100)
                                setPadding(12.dpToPx(), 8.dpToPx(), 12.dpToPx(), 8.dpToPx())
                            })
                        }
                    }
                    filter.addTextChangedListener(object : TextWatcher {
                        override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
                        override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
                        override fun afterTextChanged(s: Editable?) = rebuild()
                    })
                    addView(filter)
                    addView(listContainer)
                    rebuild()
                }
            },
        )
        listDialog.showRespectingStatusBar()
        return listDialog
    }

    val departureSearch = StopSearchField(
        fragment = this,
        hint = R.string.alarm_stop,
        onSelected = { match ->
            stop = match
            sourceManuallySelected = false
            sourceJob?.cancel()
            resetConnectionLoad()
            setSource(defaultSourceFor(match))
            loadAllDays()
        },
        onCleared = {
            stop = null
            sourceManuallySelected = false
            sourceJob?.cancel()
            resetConnectionLoad()
            boardLoading = false
            lineSpinner?.visibility = View.GONE
            directionSpinner?.visibility = View.GONE
            setSource(Constants.ALARM_SOURCE_DELFI)
            refreshLineRows()
        },
    )
    val destinationSearch = StopSearchField(
        fragment = this,
        hint = R.string.alarm_destination_station_optional,
        onSelected = { match ->
            destinationStop = match
            destination = match.name
            destLat = match.lat
            destLon = match.lon
            resetDestinationLoad()
            if (stop != null) {
                loadAllDays()
            } else {
                boardLoading = false
                lineSpinner?.visibility = View.GONE
                directionSpinner?.visibility = View.GONE
            }
        },
        onCleared = {
            destinationStop = null
            destination = ""
            destLat = 0.0
            destLon = 0.0
            resetDestinationLoad()
            val selected = stop
            if (selected != null && departureCatalogComplete && departureCatalogStationId == selected.id) {
                applyCatalog(departureCatalog)
            } else if (selected != null) {
                loadAllDays()
            } else {
                boardLoading = false
                lineSpinner?.visibility = View.GONE
                directionSpinner?.visibility = View.GONE
            }
        },
    )

    stop?.let(departureSearch::setInitialStop)
    destinationStop?.let(destinationSearch::setInitialStop)

    fun tintSpinner(sp: ProgressBar?) {
        sp?.indeterminateTintList = android.content.res.ColorStateList.valueOf(
            requireContext().menuTextColor(Prefs(requireContext()).textStyle(requireContext()))
        )
    }
    tintSpinner(lineSpinner)
    tintSpinner(directionSpinner)
    var dialog: OlDialog? = null
    dialog = requireContext().createDialog(
        title = if (existing == null) R.string.alarm_add else R.string.alarm_edit,
        action = if (existing == null) R.string.alarm_add else R.string.alarm_save,
        neutral = if (existing == null) R.string.alarm_discard else R.string.alarm_discard_changes,
        onNeutral = { showDepartureAlarmDialog() },
        secondaryAction = if (existing == null) 0 else R.string.alarm_delete,
        onSecondaryAction = {
            if (existing != null) {
                prefs.setWatchedDepartures(
                    prefs.getWatchedDepartures().filterNot { it.id == existing.id },
                )
                val statuses = alarmStatusCacheMap(prefs.alarmStatusCache).toMutableMap()
                statuses.remove(existing.id)
                prefs.alarmStatusCache = alarmStatusCacheJson(statuses)
                scheduleNextAlarmRefresh(requireContext().applicationContext)
                showDepartureAlarmDialog()
            }
        },
        iconActions = true,
        content = { container ->
            LinearLayout(container.context).apply {
                orientation = LinearLayout.VERTICAL
                addView(departureSearch.root)
                addView(destinationSearch.root)
                var timeLabel: OutlinedTextView? = null
                fun refreshTimeRow() {
                    val times = timesForDay(currentDay)
                    if (selectedDays.contains(currentDay) && dayTimes[currentDay].isNullOrEmpty() && times.isNotEmpty()) {
                        val reference = dayTimes.values.firstOrNull()
                        setDayChoice(currentDay, closestTo(times, reference) ?: times.first())
                    }
                    val sel = dayTimes[currentDay].orEmpty()
                    val selectedNumber = displayTrainNumber(dayTrainNumbers[currentDay].orEmpty())
                    val selectedRouteNumber = dayRouteNumbers[currentDay].orEmpty()
                    timeLabel?.text = alarmTimeLabel(sel, dayTrainNumbers[currentDay].orEmpty())
                    val stationPlatforms = maxOf(stop?.platformNrs?.size ?: 0, stop?.pointNrs?.size ?: 0)
                    val showLabel = stationPlatforms > 4 || isRailLine(routeLine.ifBlank { line })
                    val plat = if (sel.isEmpty() || !showLabel) null else dayPassageCache[dayParam(currentDay)]?.firstOrNull {
                        normLine(it.line) == normLine(line) && dirMatch(direction, it.direction) && it.time == sel &&
                            (selectedNumber.isEmpty() || displayTrainNumber(it.trainNumber) == selectedNumber) &&
                            (selectedRouteNumber.isBlank() || it.routeNumber == selectedRouteNumber)
                    }?.platform?.takeIf { it.isNotBlank() }
                    platformLabel?.text = plat?.let { "Steig $it" }.orEmpty()
                }
                lineRow = pickerRow(R.string.alarm_line).apply {
                    if (line.isNotEmpty()) setText(alarmLineLabel(line, "", routeNumber))
                    setOnClickListener { _ ->
                        if (boardLoading) {
                            requireContext().showToast(R.string.alarm_loading)
                            return@setOnClickListener
                        }
                        val lines = alarmRouteChoices(allPassages())
                        showListDialog(
                            R.string.alarm_line,
                            lines.map { it.label },
                            alarmRouteDetails(lines.map { it.line to it.trainNumbers }),
                        ) { index ->
                            val selected = lines.getOrNull(index) ?: return@showListDialog
                            routeLine = selected.line
                            line = selected.line
                            routeNumber = selected.routeNumber
                            setText(selected.label)
                            applyAutomaticSource()
                            direction = ""
                            dayTimes.clear()
                            dayTrainNumbers.clear()
                            dayRouteNumbers.clear()
                            selectedDays.clear()
                            refreshDaysHook?.invoke()
                            directionRow.setText(R.string.alarm_direction)
                            refreshTimeRow()
                        }
                    }
                }
                lineSpinner = ProgressBar(context).apply {
                    visibility = View.GONE
                    layoutParams = LinearLayout.LayoutParams(28.dpToPx(), 28.dpToPx()).apply {
                        marginStart = 8.dpToPx()
                    }
                }
                addView(LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = android.view.Gravity.CENTER_VERTICAL
                    addView(lineRow.apply {
                        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                    })
                    addView(lineSpinner)
                })
                directionRow = pickerRow(R.string.alarm_direction).apply {
                    if (direction.isNotEmpty()) setText(direction)
                    setOnClickListener { _ ->
                        if (boardLoading) {
                            requireContext().showToast(R.string.alarm_loading)
                            return@setOnClickListener
                        }
                        val dirs = allPassages().filter {
                            normLine(it.line) == normLine(line) &&
                                (routeNumber.isBlank() || it.routeNumber == routeNumber)
                        }.map { it.direction }.distinct().sorted()
                        showListDialog(R.string.alarm_direction, dirs) { index ->
                            direction = dirs.getOrNull(index).orEmpty()
                            setText(direction)
                            dayTimes.clear()
                            dayTrainNumbers.clear()
                            dayRouteNumbers.clear()
                            selectedDays.clear()
                            refreshDaysHook?.invoke()
                            refreshTimeRow()
                            supplementNightIfNeeded()
                        }
                    }
                }
                directionSpinner = ProgressBar(context).apply {
                    visibility = View.GONE
                    layoutParams = LinearLayout.LayoutParams(28.dpToPx(), 28.dpToPx()).apply {
                        marginStart = 8.dpToPx()
                    }
                }
                addView(LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = android.view.Gravity.CENTER_VERTICAL
                    addView(directionRow.apply {
                        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                    })
                    addView(directionSpinner)
                })
                addView(OutlinedTextView(context).apply {
                    setText(R.string.alarm_days)
                    setPadding(12.dpToPx(), 8.dpToPx(), 0, 0)
                }.also { daysHeader = it })
                val dayRow = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
                addView(dayRow)
                val dayViews = mutableMapOf<Int, OutlinedTextView>()
                val frameDrawable = GradientDrawable().apply {
                    cornerRadius = 6.dpToPx().toFloat()
                    setStroke(2.dpToPx(), requireContext().menuTextColor(Prefs(requireContext()).textStyle(requireContext())))
                }
                fun refreshDayView(view: OutlinedTextView, day: Int) {
                    val active = selectedDays.contains(day)
                    val framed = framedDay == day
                    view.alpha = if (active || framed) 1f else 0.4f
                    view.text = (if (active) "\u2713" else "") + dayLabel(day)
                    view.background = if (framed) frameDrawable else null
                }
                refreshDaysHook = { dayViews.forEach { (d, v) -> refreshDayView(v, d) } }
                DAY_ORDER.forEach { day ->
                    dayRow.addView(OutlinedTextView(context).apply {
                        dayViews[day] = this
                        refreshDayView(this, day)
                        setPadding(8.dpToPx(), 4.dpToPx(), 8.dpToPx(), 4.dpToPx())
                        setOnClickListener {
                            if (line.isBlank() || direction.isBlank()) {
                                requireContext().showToast(R.string.alarm_need_line_direction)
                                return@setOnClickListener
                            }
                            val reference = lastPickedTime
                                ?: dayTimes[currentDay]
                                ?: dayTimes.values.firstOrNull()
                            if (selectedDays.contains(day) && framedDay == day) {
                                selectedDays.remove(day)
                                setDayChoice(day, null)
                                framedDay = null
                            } else {
                                currentDay = day
                                framedDay = day
                                selectedDays.add(day)
                            }
                            if (selectedDays.contains(day) && !dayTimes.containsKey(day)) {
                                val choices = timesForDay(day)
                                setDayChoice(day, closestTo(choices, reference) ?: choices.firstOrNull())
                            }
                            dayViews.forEach { (d, v) -> refreshDayView(v, d) }
                            refreshTimeRow()
                            supplementNightIfNeeded()
                        }
                    })
                }
                val timeRowLayout = LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = android.view.Gravity.CENTER_VERTICAL
                }
                timeRowLayout.addView(OutlinedTextView(context).apply {
                    text = "\u25c0"
                    setPadding(12.dpToPx(), 8.dpToPx(), 12.dpToPx(), 8.dpToPx())
                    setOnClickListener {
                        val times = timesForDay(currentDay)
                        val idx = selectedChoiceIndex(times, currentDay)
                        if (idx > 0) {
                            val choice = times[idx - 1]
                            setDayChoice(currentDay, choice)
                            lastPickedTime = choice.time
                        }
                        refreshTimeRow()
                    }
                })
                onDayLoaded = { refreshTimeRow() }
                timeLabel = OutlinedTextView(context).apply {
                    setPadding(12.dpToPx(), 8.dpToPx(), 12.dpToPx(), 8.dpToPx())
                    setOnClickListener {
                        val times = timesForDay(currentDay)
                        showListDialog(R.string.alarm_time, times.map { it.label }) { index ->
                            val choice = times.getOrNull(index) ?: return@showListDialog
                            setDayChoice(currentDay, choice)
                            lastPickedTime = choice.time
                            refreshTimeRow()
                        }
                    }
                }
                timeRowLayout.addView(timeLabel!!)
                timeRowLayout.addView(OutlinedTextView(context).apply {
                    text = "\u25b6"
                    setPadding(12.dpToPx(), 8.dpToPx(), 12.dpToPx(), 8.dpToPx())
                    setOnClickListener {
                        val times = timesForDay(currentDay)
                        val idx = selectedChoiceIndex(times, currentDay)
                        if (idx >= 0 && idx < times.size - 1) {
                            val choice = times[idx + 1]
                            setDayChoice(currentDay, choice)
                            lastPickedTime = choice.time
                        }
                        refreshTimeRow()
                    }
                })
                addView(timeRowLayout)
                addView(OutlinedTextView(context).apply {
                    setPadding(12.dpToPx(), 0, 12.dpToPx(), 8.dpToPx())
                }.also { platformLabel = it })
                sourceRow = pickerRow(R.string.alarm_source).apply {
                    setText(sourceLabelRes(source))
                    setOnClickListener { anchor ->
                        val opts = sourceOptions()
                        showPicker(anchor, opts.map { getString(it.second) }) { index ->
                            val picked = opts.getOrNull(index) ?: return@showPicker
                            sourceManuallySelected = true
                            sourceJob?.cancel()
                            setSource(picked.first)
                        }
                    }
                }
                addView(sourceRow)
                refreshTimeRow()
            }
        },
        onAction = {
            val selected = stop
            val validDays = DAY_ORDER.filter { selectedDays.contains(it) && dayTimes[it].isNullOrEmpty().not() }
            if (selected == null || line.isEmpty() || direction.isEmpty() || validDays.isEmpty()) {
                requireContext().showToast(R.string.alarm_incomplete_selection)
                return@createDialog
            }
            val watchedList = validDays.mapIndexed { index, day ->
                val plannedTime = dayTimes[day].orEmpty()
                val trainNumber = dayTrainNumbers[day].orEmpty()
                val selectedRouteNumber = if (dayRouteNumbers.containsKey(day)) {
                    dayRouteNumbers[day].orEmpty()
                } else {
                    routeNumber
                }
                WatchedDeparture(
                    id = if (existing != null && index == 0) existing.id else UUID.randomUUID().toString(),
                    source = source,
                    stopName = selected.name,
                    stopId = selected.id,
                    lat = if (selected.lat.isNaN()) 0.0 else selected.lat,
                    lon = if (selected.lon.isNaN()) 0.0 else selected.lon,
                    line = routeLine,
                    trainNumber = trainNumber,
                    routeNumber = selectedRouteNumber,
                    direction = direction,
                    destination = destination.ifBlank { direction },
                    destLat = destLat,
                    destLon = destLon,
                    plannedTime = plannedTime,
                    days = setOf(day),
                    tripId = editedTripId(
                        existing,
                        day,
                        line,
                        direction,
                        plannedTime,
                        dayPassageCache[dayParam(day)].orEmpty(),
                        trainNumber,
                        selectedRouteNumber,
                    ),
                )
            }
            prefs.setWatchedDepartures(
                upsertWatchedDepartures(prefs.getWatchedDepartures(), watchedList, existing?.id),
            )
            if (existing != null) {
                val statuses = alarmStatusCacheMap(prefs.alarmStatusCache).toMutableMap()
                statuses.remove(existing.id)
                prefs.alarmStatusCache = alarmStatusCacheJson(statuses)
            }
            showDepartureAlarmDialog()
        },
    )
    dialog?.setOnDismissListener {
        sourceJob?.cancel()
        dialogScope.cancel()
        departureSearch.cancel()
        destinationSearch.cancel()
    }
    dialog.showRespectingStatusBar()
    if (existing != null) {
        boardLoading = true
        lineSpinner?.visibility = View.VISIBLE
        directionSpinner?.visibility = View.VISIBLE
        loadAllDays()
    }
}

internal fun filterItemIndices(items: List<String>, query: String): List<Int> {
    val normalized = query.trim().lowercase()
    if (normalized.isEmpty()) return items.indices.toList()
    return items.mapIndexedNotNull { index, label ->
        index.takeIf { label.lowercase().contains(normalized) }
    }
}

private fun lineChunks(l: String): List<Any> =
    Regex("(\\d+)|([A-Za-z]+)").findAll(normLine(l)).map {
        it.groupValues[1].toIntOrNull() as Any? ?: it.groupValues[2].uppercase()
    }.toList()

private fun compareLines(a: String, b: String): Int {
    val ka = lineChunks(a); val kb = lineChunks(b)
    val aNumeric = ka.all { it is Int }
    val bNumeric = kb.all { it is Int }
    if (aNumeric != bNumeric) return if (aNumeric) -1 else 1
    for (i in 0 until minOf(ka.size, kb.size)) {
        val x = ka[i]; val y = kb[i]
        val c = when {
            x is Int && y is Int -> x.compareTo(y)
            x is String && y is String -> x.compareTo(y)
            x is Int -> -1
            else -> 1
        }
        if (c != 0) return c
    }
    return ka.size.compareTo(kb.size)
}

private fun Fragment.restyle(view: View) {
    view.applyTextStyleRecursively(Prefs(requireContext()).textStyle(requireContext()))
}

internal fun timeChoicesForDay(
    passages: List<DepartureAlarmClient.Passage>,
    line: String,
    direction: String,
    routeNumber: String = "",
): List<AlarmTimeChoice> {
    if (line.isBlank() || direction.isBlank()) return emptyList()
    return passages.filter {
        normLine(it.line) == normLine(line) && dirMatch(direction, it.direction) &&
            (routeNumber.isBlank() || it.routeNumber == routeNumber)
    }.map {
        AlarmTimeChoice(it.time, it.trainNumber, it.trip, it.routeNumber)
    }.distinctBy {
        Triple(it.time, displayTrainNumber(it.trainNumber), it.routeNumber)
    }.sortedWith { a, b ->
        compareLines(a.time, b.time).takeIf { it != 0 }
            ?: compareLines(displayTrainNumber(a.trainNumber), displayTrainNumber(b.trainNumber)).takeIf { it != 0 }
            ?: compareLines(a.routeNumber, b.routeNumber)
    }
}

internal fun passageTimesForDay(
    passages: List<DepartureAlarmClient.Passage>,
    line: String,
    direction: String,
): List<String> = timeChoicesForDay(passages, line, direction).map { it.time }.distinct()

private fun normLine(l: String): String =
    l.lowercase().replace(Regex("^bus\\s+", RegexOption.IGNORE_CASE), "").replace(Regex("\\s+"), "")

private fun dirMatch(want: String, have: String): Boolean {
    val a = want.lowercase().trim()
    val b = have.lowercase().trim()
    if (a.isEmpty() || b.isEmpty()) return false
    return a.contains(b) || b.contains(a)
}

private fun closestTo(times: List<AlarmTimeChoice>, reference: String?): AlarmTimeChoice? {
    if (times.isEmpty()) return null
    val refMin = reference?.let { parseHhMmSafe(it) } ?: return null
    return times.minByOrNull { kotlin.math.abs((parseHhMmSafe(it.time) ?: 0) - refMin) }
}

private fun parseHhMmSafe(value: String): Int? {
    val parts = value.trim().split(":")
    if (parts.size != 2) return null
    val h = parts[0].toIntOrNull() ?: return null
    val m = parts[1].toIntOrNull() ?: return null
    return h * 60 + m
}

fun dayLabel(calendarDay: Int, locale: Locale = Locale.getDefault()): String {
    if (calendarDay !in Calendar.SUNDAY..Calendar.SATURDAY) return ""
    val symbols = DateFormatSymbols.getInstance(locale)
    val short = symbols.shortWeekdays[calendarDay].filter { it.isLetter() }
    val full = symbols.weekdays[calendarDay].filter { it.isLetter() }
    val localized = short.takeIf { it.length >= 2 } ?: full
    val fallback = DateFormatSymbols.getInstance(Locale.ENGLISH).weekdays[calendarDay]
        .filter { it.isLetter() }
    val letters = localized.takeIf { it.length >= 2 } ?: fallback
    return letters.take(2).lowercase(locale).replaceFirstChar { it.titlecase(locale) }
}

fun colorForStatus(status: AlarmStatus): Int = when (status) {
    AlarmStatus.NONE -> android.graphics.Color.GRAY
    AlarmStatus.ON_TIME -> android.graphics.Color.GREEN
    AlarmStatus.MINOR -> android.graphics.Color.parseColor("#FFA500")
    AlarmStatus.SEVERE -> android.graphics.Color.RED
}

internal fun colorForAlarmEntry(status: AlarmStatus, inObservationWindow: Boolean): Int {
    if (!inObservationWindow || status == AlarmStatus.NONE) return Color.BLACK
    return when (status) {
        AlarmStatus.ON_TIME -> Color.GREEN
        AlarmStatus.MINOR -> 0xFFFFC107.toInt()
        AlarmStatus.SEVERE -> Color.RED
        AlarmStatus.NONE -> Color.BLACK
    }
}
