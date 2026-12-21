package app.olauncher.helper

import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import app.olauncher.R
import app.olauncher.data.AlarmStatus
import app.olauncher.data.BoardEntry
import app.olauncher.data.Constants
import app.olauncher.data.Prefs
import app.olauncher.data.WatchedDeparture
import app.olauncher.data.todayCalendarDay
import app.olauncher.ui.widget.OutlinedTextView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Calendar
import java.util.UUID

private val DAY_ORDER = listOf(
    Calendar.MONDAY, Calendar.TUESDAY, Calendar.WEDNESDAY, Calendar.THURSDAY,
    Calendar.FRIDAY, Calendar.SATURDAY, Calendar.SUNDAY,
)

fun Fragment.showDepartureAlarmDialog() {
    val prefs = Prefs(requireContext())
    var dialog: OlDialog? = null
    fun rebuild() {
        dialog?.dismiss()
        showDepartureAlarmDialog()
    }
    val watched = prefs.getWatchedDepartures()
    val statusCache = prefs.alarmStatusCache
    val nowCal = Calendar.getInstance()
    val nowDay = nowCal.get(Calendar.DAY_OF_WEEK)
    val nowMin = nowCal.get(Calendar.HOUR_OF_DAY) * 60 + nowCal.get(Calendar.MINUTE)
    fun occurrenceMin(day: Int, time: String): Int? {
        val m = parseHhMmSafe(time) ?: return null
        val delta = (day - nowDay + 7) % 7
        return delta * 1440 + m
    }
    fun listSortKey(item: WatchedDeparture): Long {
        val keys = DAY_ORDER.filter { item.days.contains(it) }
            .mapNotNull { occurrenceMin(it, item.plannedTime) }
        if (keys.isEmpty()) return Long.MAX_VALUE
        return keys.minOf { a ->
            val elapsed = nowMin - a
            when {
                elapsed in 0..Constants.ALARM_LIST_GRACE_MINUTES -> a.toLong()
                a >= nowMin -> a.toLong()
                else -> a + 7L * 1440
            }
        }
    }
    dialog = requireContext().createDialog(
        title = R.string.alarm_dialog_title,
        action = R.string.alarm_add,
        content = { container ->
            LinearLayout(container.context).apply {
                orientation = LinearLayout.VERTICAL
                addView(OutlinedTextView(context).apply {
                    setText(R.string.alarm_refresh)
                    setPadding(12.dpToPx(), 8.dpToPx(), 12.dpToPx(), 8.dpToPx())
                    setOnClickListener {
                        lifecycleScope.launch(Dispatchers.IO) {
                            DepartureAlarmClient.refreshStatuses(requireContext())
                            scheduleNextAlarmRefresh(requireContext())
                            launch(Dispatchers.Main) { rebuild() }
                        }
                    }
                })
                if (watched.isEmpty()) {
                    addView(OutlinedTextView(context).apply { setText(R.string.alarm_empty) })
                }
                watched.sortedWith(compareBy { listSortKey(it) }).forEach { item ->
                    val status = runCatching {
                        AlarmStatus.valueOf(
                            org.json.JSONObject(statusCache).optString(item.id, AlarmStatus.NONE.name)
                        )
                    }.getOrDefault(AlarmStatus.NONE)
                    val statusLabel = when (status) {
                        AlarmStatus.ON_TIME -> R.string.alarm_status_on_time
                        AlarmStatus.MINOR -> R.string.alarm_status_minor
                        AlarmStatus.SEVERE -> R.string.alarm_status_severe
                        AlarmStatus.NONE -> 0
                    }
                    addView(OutlinedTextView(context).apply {
                        val days = DAY_ORDER.filter { item.days.contains(it) }
                            .joinToString("") { dayLabel(it) }
                        text = buildString {
                            append(days)
                            append(" ").append(item.plannedTime)
                            append(" · ").append(item.stopName)
                            if (item.direction.isNotBlank()) append(" → ").append(item.direction)
                            append(" · ").append(item.line)
                            if (statusLabel != 0) {
                                append(" · ")
                                append(context.getString(statusLabel))
                                setTextColor(colorForStatus(status))
                            }
                        }
                        setPadding(12.dpToPx(), 8.dpToPx(), 12.dpToPx(), 8.dpToPx())
                        setOnClickListener {
                            requireContext().createDialog(
                                title = R.string.alarm_delete,
                                action = R.string.alarm_delete,
                                neutral = R.string.alarm_route,
                                messageText = text,
                                onNeutral = {
                                    val dest = item.destination.ifBlank { item.direction.ifBlank { item.line } }
                                    requireContext().openTransitRoute(
                                        item.stopName, dest,
                                        item.lat, item.lon, item.destLat, item.destLon,
                                    )
                                },
                                onAction = {
                                    prefs.setWatchedDepartures(prefs.getWatchedDepartures() - item)
                                    rebuild()
                                },
                            ).showRespectingStatusBar()
                        }
                    })
                }
                restyle(this)
            }
        },
        onAction = { showAddDepartureDialog() },
    )
    dialog.showRespectingStatusBar()
}

private fun Fragment.showAddDepartureDialog() {
    var source = Constants.ALARM_SOURCE_GTFSDE
    var stop: DepartureAlarmClient.StopInfo? = null
    var line: String = ""
    var direction: String = ""
    val dayTimes = mutableMapOf<Int, String>()
    var currentDay: Int = Calendar.getInstance().get(Calendar.DAY_OF_WEEK)
    val selectedDays = mutableSetOf<Int>()
    var framedDay: Int? = null
    val dayPassageCache = mutableMapOf<String, List<DepartureAlarmClient.Passage>>()
    lateinit var sourceRow: OutlinedTextView
    lateinit var stopSearch: EditText
    lateinit var lineRow: OutlinedTextView
    lateinit var directionRow: OutlinedTextView
    lateinit var destinationRow: OutlinedTextView
    var destination = ""
    var destLat = 0.0
    var destLon = 0.0
    var daysHeader: OutlinedTextView? = null
    var searchJob: Job? = null
    var catalogJob: Job? = null
    var destinationJob: Job? = null
    var destinationListDialog: OlDialog? = null
    var searchSpinner: ProgressBar? = null
    var pickingStop = false
    var boardLoading = false
    var lineSpinner: ProgressBar? = null
    var directionSpinner: ProgressBar? = null
    var onClearSearch: (() -> Unit)? = null
    var refreshDaysHook: (() -> Unit)? = null
    var lastPickedTime: String? = null
    var platformLabel: OutlinedTextView? = null
    val loadedDays = mutableSetOf<String>()
    val dayRetries = mutableMapOf<String, Int>()
    var onDayLoaded: (() -> Unit)? = null
    var serverQuery = ""
    var allServerMatches: List<DepartureAlarmClient.StopInfo> = emptyList()
    val searchHandler = Handler(Looper.getMainLooper())
    var serverRunnable: Runnable? = null

    fun dayParam(calendarDay: Int): String {
        val calendar = Calendar.getInstance()
        val today = calendar.get(Calendar.DAY_OF_WEEK)
        calendar.add(Calendar.DAY_OF_YEAR, (calendarDay - today + 7) % 7)
        return "%04d%02d%02d".format(
            calendar.get(Calendar.YEAR), calendar.get(Calendar.MONTH) + 1, calendar.get(Calendar.DAY_OF_MONTH)
        )
    }

    fun pickerRow(label: Int): OutlinedTextView =
        OutlinedTextView(requireContext()).apply {
            setText(label)
            setPadding(12.dpToPx(), 8.dpToPx(), 12.dpToPx(), 8.dpToPx())
        }

    fun allPassages(): List<DepartureAlarmClient.Passage> =
        dayPassageCache.values.flatten().distinct()

    fun refreshLineRows() {
        val lineCount = allPassages().map { normLine(it.line) }.distinct().size
        if (line.isEmpty())
            lineRow.setText(getString(R.string.alarm_line) + if (boardLoading || lineCount == 0) "" else " ($lineCount)")
        if (direction.isEmpty()) {
            val dirCount = if (line.isBlank()) 0 else allPassages()
                .filter { normLine(it.line) == normLine(line) }.map { it.direction }.distinct().size
            directionRow.setText(getString(R.string.alarm_direction) +
                if (boardLoading || line.isBlank() || dirCount == 0) "" else " ($dirCount)")
        }
        daysHeader?.text = getString(R.string.alarm_days)
    }

    fun loadDayPassages(day: Int, force: Boolean = false, onLoaded: (() -> Unit)? = null) {
        val selected = stop ?: return
        val key = dayParam(day)
        if (!force && loadedDays.contains(key) && dayPassageCache.containsKey(key)) {
            refreshLineRows()
            onLoaded?.invoke()
            return
        }
        loadedDays.add(key)
        GlobalScope.launch(Dispatchers.IO) {
            val result = DepartureAlarmClient.fetchPlannedDepartures(
                selected.lat,
                selected.lon,
                key,
                selected.allPoints() + selected.pointNrs.values,
            )
            if (result.isNotEmpty()) {
                dayPassageCache[key] = (dayPassageCache[key].orEmpty() + result).distinct()
            }
            val error = DepartureAlarmClient.lastBoardError
            launch(Dispatchers.Main) {
                if (result.isEmpty() && error != null)
                    requireContext().showToast(getString(R.string.alarm_load_failed, error))
                if (result.isNotEmpty()) {
                    boardLoading = false
                    lineSpinner?.visibility = View.GONE
                    directionSpinner?.visibility = View.GONE
                }
                refreshLineRows()
                onLoaded?.invoke()
                onDayLoaded?.invoke()
                if (result.isEmpty() && (dayRetries[key] ?: 0) < 3) {
                    dayRetries[key] = (dayRetries[key] ?: 0) + 1
                    GlobalScope.launch(Dispatchers.IO) {
                        delay(2000)
                        loadDayPassages(day, force = true)
                    }
                }
            }
        }
    }

    fun loadAllDays() {
        val selected = stop ?: return
        val firstDay = Calendar.getInstance().get(Calendar.DAY_OF_WEEK)
        catalogJob?.cancel()
        catalogJob = GlobalScope.launch(Dispatchers.IO) {
          try {
            val near = DepartureAlarmClient.searchStopsNear(selected.lat, selected.lon, 400)
                .filter { it.name.trim().lowercase() == selected.name.trim().lowercase() }
            val nrs = (near.flatMap { it.platformNrs + it.stopNr } +
                selected.platformNrs + selected.stopNr + sequenceOf(selected.id.toLongOrNull() ?: 0))
                .filter { it > 0 }.distinct()
            val names = (near.flatMap { it.platformNames.entries.map { e -> e.key to e.value } } +
                selected.platformNames.entries.map { e -> e.key to e.value } +
                listOfNotNull(selected.stopNr.takeIf { it > 0 }?.let { it to selected.name }))
                .toMap()
            val pointNrs = (near.flatMap { it.pointNrs.entries.map { e -> e.key to e.value } } +
                selected.pointNrs.entries.map { e -> e.key to e.value })
                .toMap()
            val kvgLabels = try {
                DepartureAlarmClient.kvgPlatformLabels(selected.lat, selected.lon, pointNrs)
            } catch (e: Exception) { emptyMap() }
            val namesWithLabels = names + kvgLabels
            val catalog = DepartureAlarmClient.fetchStopCatalog(
                selected.lat, selected.lon, selected.stopNr, nrs, 7, namesWithLabels, pointNrs,
                stationCenters = near
                    .filter { it.name.trim().lowercase() == selected.name.trim().lowercase() }
                    .map { it.lat to it.lon } + (selected.lat to selected.lon),
            )
            launch(Dispatchers.Main) {
                if (catalog.isNotEmpty()) {
                    catalog.forEach { (day, passages) ->
                        if (passages.isNotEmpty()) {
                            dayPassageCache[day] = passages
                            loadedDays.add(day)
                        }
                    }
                    boardLoading = false
                    lineSpinner?.visibility = View.GONE
                    directionSpinner?.visibility = View.GONE
                } else if (DepartureAlarmClient.lastBoardError != null) {
                    requireContext().showToast(getString(R.string.alarm_load_failed, DepartureAlarmClient.lastBoardError))
                }
                DAY_ORDER.forEach { day ->
                    val key = dayParam(day)
                    if (dayPassageCache.containsKey(key) && !loadedDays.contains(key)) loadedDays.add(key)
                }
                refreshLineRows()
                onDayLoaded?.invoke()
                if (catalog.isEmpty()) {
                    DAY_ORDER.forEach { day -> loadDayPassages(day) }
                } else {
                    loadDayPassages(firstDay, force = true)
                }
            }
          } catch (e: Exception) {
            launch(Dispatchers.Main) {
                requireContext().showToast(getString(R.string.alarm_load_failed, e.message ?: "error"))
                DAY_ORDER.forEach { day -> loadDayPassages(day) }
            }
          }
        }
    }

    fun sourceOptions(): List<Pair<String, Int>> {
        val sel = stop
        val opts = mutableListOf<Pair<String, Int>>()
        if (sel != null) {
            when (DepartureAlarmClient.regionSourceFor(sel.lat, sel.lon, sel.id)) {
                Constants.ALARM_SOURCE_KVG -> opts.add(Constants.ALARM_SOURCE_KVG to R.string.alarm_source_kvg)
                Constants.ALARM_SOURCE_VBB -> opts.add(Constants.ALARM_SOURCE_VBB to R.string.alarm_source_vbb)
            }
        }
        opts.add(Constants.ALARM_SOURCE_GTFSDE to R.string.alarm_source_gtfsde)
        opts.add(Constants.ALARM_SOURCE_NAHSH to R.string.alarm_source_nahsh)
        return opts
    }

    fun defaultSourceFor(sel: DepartureAlarmClient.StopInfo?): String =
        sel?.let { DepartureAlarmClient.regionSourceFor(it.lat, it.lon, it.id) }.orEmpty()
            .ifEmpty { Constants.ALARM_SOURCE_GTFSDE }

    fun sourceLabelRes(s: String): Int = when (s) {
        Constants.ALARM_SOURCE_KVG -> R.string.alarm_source_kvg
        Constants.ALARM_SOURCE_VBB -> R.string.alarm_source_vbb
        Constants.ALARM_SOURCE_NAHSH -> R.string.alarm_source_nahsh
        else -> R.string.alarm_source_gtfsde
    }

    fun timesForDay(day: Int): List<String> = passageTimesForDay(
        dayPassageCache[dayParam(day)].orEmpty(),
        line,
        direction,
    )

    fun showPicker(anchor: View, items: List<String>, onPick: (Int) -> Unit) {
        if (items.isEmpty()) {
            requireContext().showToast(R.string.alarm_empty)
            return
        }
        anchor.showPopupMenu(
            configure = { menu -> items.forEachIndexed { index, label -> menu.add(0, index, index, label) } },
        ) { item -> onPick(item.itemId); true }
    }

    fun showListDialog(title: Int, items: List<String>, onPick: (Int) -> Unit): OlDialog? {
        if (items.isEmpty()) {
            requireContext().showToast(R.string.alarm_empty)
            return null
        }
        var listDialog: OlDialog? = null
        listDialog = requireContext().createDialog(
            title = title,
            action = R.string.close,
            content = { container ->
                LinearLayout(container.context).apply {
                    orientation = LinearLayout.VERTICAL
                    items.forEachIndexed { index, label ->
                        addView(OutlinedTextView(context).apply {
                            text = label
                            setPadding(12.dpToPx(), 8.dpToPx(), 12.dpToPx(), 8.dpToPx())
                            setOnClickListener {
                                onPick(index)
                                listDialog?.dismiss()
                            }
                        })
                    }
                }
            },
        )
        listDialog.showRespectingStatusBar()
        return listDialog
    }

    fun tintSpinner(sp: ProgressBar?) {
        sp?.indeterminateTintList = android.content.res.ColorStateList.valueOf(
            requireContext().menuTextColor(Prefs(requireContext()).textStyle(requireContext()))
        )
    }
    tintSpinner(searchSpinner)
    tintSpinner(lineSpinner)
    tintSpinner(directionSpinner)
    var dialog: OlDialog? = null
    fun dialogActive(): Boolean = dialog?.let { it.isShowing && !it.isDismissing } == true
    dialog = requireContext().createDialog(
        title = R.string.alarm_add,
        action = R.string.alarm_confirm_title,
        content = { container ->
            LinearLayout(container.context).apply {
                orientation = LinearLayout.VERTICAL
                val stopListContainer = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
                val stopListScroll = ScrollView(context).apply {
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, 180.dpToPx()
                    )
                    addView(stopListContainer)
                    visibility = View.GONE
                }
                val stopListHeader = OutlinedTextView(context).apply {
                    setPadding(12.dpToPx(), 8.dpToPx(), 12.dpToPx(), 8.dpToPx())
                    setOnClickListener {
                        stopListScroll.visibility =
                            if (stopListScroll.visibility == View.VISIBLE) View.GONE else View.VISIBLE
                    }
                }
                fun renderStopList(matches: List<DepartureAlarmClient.StopInfo>) {
                    stopListContainer.removeAllViews()
                    matches.forEach { match ->
                        val selected = stop?.id == match.id && stop?.name == match.name
                        stopListContainer.addView(OutlinedTextView(context).apply {
                            text = (if (selected) "\u2713 " else "") + match.name
                            alpha = if (selected) 1f else 0.7f
                            setPadding(12.dpToPx(), 6.dpToPx(), 12.dpToPx(), 6.dpToPx())
                            setOnClickListener {
                                stop = match
                                pickingStop = true
                                stopSearch.setText(match.name)
                                renderStopList(allServerMatches)
                                stopListScroll.visibility = View.GONE
                                stopListHeader.text = match.name
                                line = ""
                                direction = ""
                            destination = ""
                            destLat = 0.0
                            destLon = 0.0
                                destination = ""
                            destLat = 0.0
                            destLon = 0.0
                                destLat = 0.0
                                destLon = 0.0
                                dayTimes.clear()
                                selectedDays.clear()
                                refreshDaysHook?.invoke()
                                dayPassageCache.clear()
                                loadedDays.clear()
                                dayRetries.clear()
                                boardLoading = true
                                lineSpinner?.visibility = View.VISIBLE
                                directionSpinner?.visibility = View.VISIBLE
                                source = defaultSourceFor(match)
                                sourceRow.setText(sourceLabelRes(source))
                                refreshLineRows()
                                loadAllDays()
                            }
                        })
                    }
                    stopListHeader.text = matches.size.toString() + " " + getString(R.string.alarm_stop)
                    stopListScroll.visibility = if (matches.isEmpty()) View.GONE else View.VISIBLE
                    restyle(stopListContainer)
                    restyle(stopListHeader)
                }

                fun currentQuery(): String = stopSearch.text.toString().trim()

                fun filterLocal(query: String) = allServerMatches.filter {
                    it.name.contains(query, ignoreCase = true)
                }

                fun launchServerSearch() {
                    val query = currentQuery()
                    if (query.length < 3) return
                    serverQuery = query
                    searchJob?.cancel()
                    searchSpinner?.visibility = View.VISIBLE
                    searchJob = GlobalScope.launch(Dispatchers.IO) {
                        val local = DepartureAlarmClient.searchStopsLocal(requireContext(), query)
                        launch(Dispatchers.Main) {
                            if (!isActive) return@launch
                            allServerMatches = local
                            renderStopList(filterLocal(currentQuery()))
                        }
                        val matches = DepartureAlarmClient.searchStopsOnline(requireContext(), query)
                        launch(Dispatchers.Main) {
                            if (!isActive) return@launch
                            searchSpinner?.visibility = View.GONE
                            allServerMatches = matches
                            renderStopList(filterLocal(currentQuery()))
                        }
                    }
                }

                stopSearch = EditText(context).apply {
                    hint = getString(R.string.alarm_stop)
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
                            serverRunnable?.let { searchHandler.removeCallbacks(it) }
                            serverRunnable = null
                            if (query.length < 3) {
                                searchJob?.cancel()
                                allServerMatches = emptyList()
                                serverQuery = ""
                                searchSpinner?.visibility = View.GONE
                                stopListContainer.removeAllViews()
                                stopListScroll.visibility = View.GONE
                                stopListHeader.text = ""
                                return
                            }
                            renderStopList(filterLocal(query))
                            val needServer = serverQuery.isEmpty() ||
                                !query.startsWith(serverQuery, ignoreCase = true)
                            if (needServer) {
                                searchSpinner?.visibility = View.VISIBLE
                                serverRunnable = Runnable { launchServerSearch() }
                                searchHandler.postDelayed(serverRunnable!!, 1500)
                            }
                        }
                        override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                        override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
                    })
                }
                addView(LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = android.view.Gravity.CENTER_VERTICAL
                    addView(stopSearch.apply {
                        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                    })
                    addView(OutlinedTextView(context).apply {
                        text = "\u2715"
                        setPadding(12.dpToPx(), 8.dpToPx(), 12.dpToPx(), 8.dpToPx())
                        setOnClickListener { onClearSearch?.invoke() }
                    })
                })
                addView(LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = android.view.Gravity.CENTER_VERTICAL
                    addView(stopListHeader.apply {
                        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                    })
                    searchSpinner = ProgressBar(context).apply {
                        visibility = View.GONE
                        layoutParams = LinearLayout.LayoutParams(24.dpToPx(), 24.dpToPx()).apply {
                            marginStart = 8.dpToPx()
                        }
                    }.also { addView(it) }
                })
                addView(stopListScroll)
                var timeLabel: OutlinedTextView? = null
                fun refreshTimeRow() {
                    if (!loadedDays.contains(dayParam(currentDay))) loadDayPassages(currentDay)
                    val times = timesForDay(currentDay)
                    if (selectedDays.contains(currentDay) && dayTimes[currentDay].isNullOrEmpty() && times.isNotEmpty()) {
                        val reference = dayTimes.values.firstOrNull()
                        dayTimes[currentDay] = closestTo(times, reference) ?: times.first()
                    }
                    timeLabel?.text = dayTimes[currentDay].orEmpty()
                    val sel = dayTimes[currentDay].orEmpty()
                    val stationPlatforms = maxOf(stop?.platformNrs?.size ?: 0, stop?.pointNrs?.size ?: 0)
                    val isTrainLine = Regex("(?i)^(ICE|IC|EC|RE|RB|IR|S|U)M?\\d*$").matches(line.trim())
                    val showLabel = stationPlatforms > 4 || isTrainLine
                    val plat = if (sel.isEmpty() || !showLabel) null else dayPassageCache[dayParam(currentDay)]?.firstOrNull {
                        normLine(it.line) == normLine(line) && dirMatch(direction, it.direction) && it.time == sel
                    }?.platform?.takeIf { it.isNotBlank() }
                    platformLabel?.text = plat?.let { "Steig $it" }.orEmpty()
                }
                lineRow = pickerRow(R.string.alarm_line).apply {
                    setOnClickListener { _ ->
                        if (boardLoading) {
                            requireContext().showToast(R.string.alarm_loading)
                            return@setOnClickListener
                        }
                        val lines = allPassages().map { it.line }.distinct().sorted()
                        showListDialog(R.string.alarm_line, lines) { index ->
                            line = lines.getOrNull(index).orEmpty()
                            setText(line)
                            direction = ""
                            destination = ""
                            destLat = 0.0
                            destLon = 0.0
                            dayTimes.clear()
                            selectedDays.clear()
                            refreshDaysHook?.invoke()
                            directionRow.setText(R.string.alarm_direction)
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
                    setOnClickListener { _ ->
                        if (boardLoading) {
                            requireContext().showToast(R.string.alarm_loading)
                            return@setOnClickListener
                        }
                        val dirs = allPassages().filter { normLine(it.line) == normLine(line) }
                            .map { it.direction }.distinct().sorted()
                        showListDialog(R.string.alarm_direction, dirs) { index ->
                            direction = dirs.getOrNull(index).orEmpty()
                            setText(direction)
                            dayTimes.clear()
                            selectedDays.clear()
                            refreshDaysHook?.invoke()
                            refreshTimeRow()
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
                destinationRow = pickerRow(R.string.alarm_destination).apply {
                    setOnClickListener { _ ->
                        if (line.isBlank() || direction.isBlank()) {
                            requireContext().showToast(R.string.alarm_need_line_direction)
                            return@setOnClickListener
                        }
                        val exact = dayPassageCache[dayParam(currentDay)]
                            ?.firstOrNull {
                                normLine(it.line) == normLine(line) &&
                                    dirMatch(direction, it.direction) &&
                                    it.time == dayTimes[currentDay]
                            }
                        val passage = exact ?: allPassages().firstOrNull {
                            normLine(it.line) == normLine(line) && dirMatch(direction, it.direction)
                        }
                        if (passage == null || passage.trip.isBlank()) {
                            requireContext().showToast(R.string.alarm_need_line_direction)
                            return@setOnClickListener
                        }
                        val requestedLine = line
                        val requestedDirection = direction
                        val requestedDay = currentDay
                        val requestedTime = dayTimes[currentDay]
                        destinationJob?.cancel()
                        destinationRow.isEnabled = false
                        destinationRow.setText(R.string.alarm_loading)
                        destinationJob = lifecycleScope.launch {
                            try {
                                val stops = withContext(Dispatchers.IO) {
                                    DepartureAlarmClient.fetchTripStops(passage.trip)
                                        .filter { it.seq > passage.seq }
                                }
                                if (!isAdded || !dialogActive() ||
                                    requestedLine != line || requestedDirection != direction ||
                                    requestedDay != currentDay || requestedTime != dayTimes[currentDay]
                                ) return@launch
                                if (stops.isEmpty()) {
                                    requireContext().showToast(R.string.alarm_empty)
                                    return@launch
                                }
                                destinationListDialog = showListDialog(
                                    R.string.alarm_destination,
                                    stops.map { it.name },
                                ) { index ->
                                    val stop = stops.getOrNull(index) ?: return@showListDialog
                                    destination = stop.name
                                    destLat = stop.lat
                                    destLon = stop.lon
                                    destinationRow.setText(destination)
                                    destinationListDialog = null
                                }
                            } finally {
                                if (isActive && isAdded && dialogActive()) {
                                    destinationRow.isEnabled = true
                                    if (destination.isBlank()) {
                                        destinationRow.setText(R.string.alarm_destination)
                                    } else {
                                        destinationRow.setText(destination)
                                    }
                                }
                            }
                        }
                    }
                }
                addView(destinationRow)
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
                                dayTimes.remove(day)
                                framedDay = null
                            } else {
                                currentDay = day
                                framedDay = day
                                selectedDays.add(day)
                            }
                            loadDayPassages(day) {
                                if (selectedDays.contains(day) && !dayTimes.containsKey(day)) {
                                    dayTimes[day] = closestTo(timesForDay(day), reference)
                                        ?: timesForDay(day).firstOrNull().orEmpty()
                                }
                                dayViews.forEach { (d, v) -> refreshDayView(v, d) }
                                refreshTimeRow()
                            }
                            dayViews.forEach { (d, v) -> refreshDayView(v, d) }
                            refreshTimeRow()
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
                        val idx = times.indexOf(dayTimes[currentDay].orEmpty())
                        if (idx > 0) dayTimes[currentDay] = times[idx - 1]
                        lastPickedTime = dayTimes[currentDay]
                        refreshTimeRow()
                    }
                })
                onDayLoaded = { refreshTimeRow() }
                timeLabel = OutlinedTextView(context).apply {
                    setPadding(12.dpToPx(), 8.dpToPx(), 12.dpToPx(), 8.dpToPx())
                    setOnClickListener {
                        val times = timesForDay(currentDay)
                        showListDialog(R.string.alarm_time, times) { index ->
                            dayTimes[currentDay] = times.getOrNull(index).orEmpty()
                            lastPickedTime = dayTimes[currentDay]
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
                        val idx = times.indexOf(dayTimes[currentDay].orEmpty())
                        if (idx >= 0 && idx < times.size - 1) dayTimes[currentDay] = times[idx + 1]
                        lastPickedTime = dayTimes[currentDay]
                        refreshTimeRow()
                    }
                })
                addView(timeRowLayout)
                addView(OutlinedTextView(context).apply {
                    setPadding(12.dpToPx(), 0, 12.dpToPx(), 8.dpToPx())
                }.also { platformLabel = it })
                sourceRow = pickerRow(R.string.alarm_source).apply {
                    setText(R.string.alarm_source_gtfsde)
                    setOnClickListener { anchor ->
                        val opts = sourceOptions()
                        showPicker(anchor, opts.map { getString(it.second) }) { index ->
                            val picked = opts.getOrNull(index) ?: return@showPicker
                            source = picked.first
                            setText(picked.second)
                        }
                    }
                }
                addView(sourceRow)
                onClearSearch = {
                    pickingStop = true
                    searchSpinner?.visibility = View.GONE
                    stopSearch.setText("")
                    stop = null
                    line = ""
                    direction = ""
                    dayTimes.clear()
                    selectedDays.clear()
                    dayPassageCache.clear()
                    loadedDays.clear()
                    dayRetries.clear()
                    boardLoading = false
                    lineSpinner?.visibility = View.GONE
                    directionSpinner?.visibility = View.GONE
                    source = Constants.ALARM_SOURCE_GTFSDE
                    sourceRow.setText(R.string.alarm_source_gtfsde)
                    stopListContainer.removeAllViews()
                    stopListScroll.visibility = View.GONE
                    stopListHeader.text = ""
                    refreshLineRows()
                    dayViews.forEach { (d, v) -> refreshDayView(v, d) }
                    refreshTimeRow()
                }
            }
        },
        onAction = {
            val selected = stop
            val validDays = selectedDays.filter { dayTimes[it].isNullOrEmpty().not() }
            if (selected == null || line.isEmpty() || direction.isEmpty() || validDays.isEmpty()) {
                requireContext().showToast(R.string.alarm_empty)
                return@createDialog
            }
            val watchedList = validDays.map { day ->
                WatchedDeparture(
                    id = UUID.randomUUID().toString(),
                    source = source,
                    stopName = selected.name,
                    stopId = selected.id,
                    lat = if (selected.lat.isNaN()) 0.0 else selected.lat,
                    lon = if (selected.lon.isNaN()) 0.0 else selected.lon,
                    line = line,
                    direction = direction,
                    destination = destination.ifBlank { direction },
                    destLat = destLat,
                    destLon = destLon,
                    plannedTime = dayTimes[day].orEmpty(),
                    days = setOf(day),
                    tripId = dayPassageCache[dayParam(day)]
                        ?.firstOrNull {
                            normLine(it.line) == normLine(line) &&
                                dirMatch(direction, it.direction) &&
                                it.time == dayTimes[day]
                        }?.trip.orEmpty(),
                )
            }
            showConfirmDepartureDialog(watchedList)
        },
    )
    dialog?.setOnDismissListener {
        destinationJob?.cancel()
        destinationListDialog?.dismiss()
    }
    dialog.showRespectingStatusBar()
}


private fun Fragment.showConfirmDepartureDialog(watched: List<WatchedDeparture>) {
    val prefs = Prefs(requireContext())
    val summary = watched.joinToString("\n") { w ->
        dayLabel(w.days.first()) + " " + w.plannedTime + " \u00b7 " + w.stopName + " \u2192 " + w.direction + " \u00b7 " + w.line
    }
    requireContext().createDialog(
        title = R.string.alarm_confirm_title,
        action = R.string.alarm_confirm,
        messageText = summary,
        onAction = {
            prefs.setWatchedDepartures(prefs.getWatchedDepartures() + watched)
            showDepartureAlarmDialog()
        },
    ).showRespectingStatusBar()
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

internal fun passageTimesForDay(
    passages: List<DepartureAlarmClient.Passage>,
    line: String,
    direction: String,
): List<String> {
    if (line.isBlank() || direction.isBlank()) return emptyList()
    return passages.filter {
        normLine(it.line) == normLine(line) && dirMatch(direction, it.direction)
    }.map { it.time }.distinct().sortedWith(::compareLines)
}

private fun normLine(l: String): String =
    l.lowercase().replace(Regex("^bus\\s+", RegexOption.IGNORE_CASE), "").replace(Regex("\\s+"), "")

private fun dirMatch(want: String, have: String): Boolean {
    val a = want.lowercase().trim()
    val b = have.lowercase().trim()
    if (a.isEmpty() || b.isEmpty()) return false
    return a.contains(b) || b.contains(a)
}

private fun closestTo(times: List<String>, reference: String?): String? {
    if (times.isEmpty()) return null
    val refMin = reference?.let { parseHhMmSafe(it) } ?: return null
    return times.minByOrNull { kotlin.math.abs((parseHhMmSafe(it) ?: 0) - refMin) }
}

private fun parseHhMmSafe(value: String): Int? {
    val parts = value.trim().split(":")
    if (parts.size != 2) return null
    val h = parts[0].toIntOrNull() ?: return null
    val m = parts[1].toIntOrNull() ?: return null
    return h * 60 + m
}

fun dayLabel(calendarDay: Int): String {
    val labels = "MTWTFSS"
    val index = DAY_ORDER.indexOf(calendarDay)
    return labels.getOrNull(index)?.toString().orEmpty()
}

fun colorForStatus(status: AlarmStatus): Int = when (status) {
    AlarmStatus.NONE -> android.graphics.Color.GRAY
    AlarmStatus.ON_TIME -> android.graphics.Color.GREEN
    AlarmStatus.MINOR -> android.graphics.Color.parseColor("#FFA500")
    AlarmStatus.SEVERE -> android.graphics.Color.RED
}
