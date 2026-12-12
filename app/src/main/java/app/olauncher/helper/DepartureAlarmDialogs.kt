package app.olauncher.helper

import android.graphics.Color
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import androidx.fragment.app.Fragment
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
import kotlinx.coroutines.launch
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
    dialog = requireContext().createDialog(
        title = R.string.alarm_dialog_title,
        action = R.string.alarm_add,
        content = { container ->
            LinearLayout(container.context).apply {
                orientation = LinearLayout.VERTICAL
                if (watched.isEmpty()) {
                    addView(OutlinedTextView(context).apply { setText(R.string.alarm_empty) })
                }
                watched.forEach { item ->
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
                            append(item.line)
                            if (item.direction.isNotBlank()) append(" › ").append(item.direction)
                            append(" · ").append(item.plannedTime)
                            append(" · ").append(item.stopName)
                            append(" · ").append(days)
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
                                messageText = text,
                                onAction = {
                                    prefs.setWatchedDepartures(prefs.getWatchedDepartures() - item)
                                    rebuild()
                                },
                            ).showRespectingStatusBar()
                        }
                    })
                }
            }
        },
        onAction = { showAddDepartureDialog() },
    )
    dialog.showRespectingStatusBar()
}

private fun Fragment.showAddDepartureDialog() {
    var source = Constants.ALARM_SOURCE_NAHSH
    var catalog: List<DepartureAlarmClient.StopInfo> = emptyList()
    var stop: DepartureAlarmClient.StopInfo? = null
    var board: List<BoardEntry> = emptyList()
    var line: String = ""
    var time: String = ""
    val selectedDays = DAY_ORDER.toMutableSet()
    lateinit var sourceRow: OutlinedTextView
    lateinit var stopSearch: EditText
    lateinit var lineRow: OutlinedTextView
    lateinit var timeRow: OutlinedTextView

    fun pickerRow(label: Int, initial: Int): OutlinedTextView =
        OutlinedTextView(requireContext()).apply {
            setText(label)
            setPadding(12.dpToPx(), 8.dpToPx(), 12.dpToPx(), 8.dpToPx())
        }

    fun loadCatalog() {
        GlobalScope.launch(Dispatchers.IO) {
            catalog = DepartureAlarmClient.fetchStopCatalog(requireContext())
        }
    }

    fun loadBoard() {
        val selected = stop ?: return
        GlobalScope.launch(Dispatchers.IO) {
            board = DepartureAlarmClient.fetchBoard(source, selected.lat, selected.lon)
        }
    }

    fun showPicker(anchor: View, items: List<String>, onPick: (Int) -> Unit) {
        if (items.isEmpty()) {
            requireContext().showToast(R.string.alarm_empty)
            return
        }
        anchor.showPopupMenu(
            configure = { menu -> items.forEachIndexed { index, label -> menu.add(0, index, index, label) } },
        ) { item -> onPick(item.itemId); true }
    }

    var dialog: OlDialog? = null
    dialog = requireContext().createDialog(
        title = R.string.alarm_add,
        action = R.string.alarm_confirm_title,
        content = { container ->
            LinearLayout(container.context).apply {
                orientation = LinearLayout.VERTICAL
                sourceRow = pickerRow(R.string.alarm_source, R.string.alarm_source_nahsh).apply {
                    setText(R.string.alarm_source_nahsh)
                    setOnClickListener { anchor ->
                        showPicker(anchor, listOf(getString(R.string.alarm_source_nahsh), getString(R.string.alarm_source_gtfsde))) { index ->
                            source = if (index == 1) Constants.ALARM_SOURCE_GTFSDE else Constants.ALARM_SOURCE_NAHSH
                            setText(if (index == 1) R.string.alarm_source_gtfsde else R.string.alarm_source_nahsh)
                            stop = null
                            catalog = emptyList()
                            loadCatalog()
                        }
                    }
                }
                addView(sourceRow)
                stopSearch = EditText(context).apply {
                    hint = getString(R.string.alarm_stop)
                    setSingleLine()
                    imeOptions = EditorInfo.IME_ACTION_SEARCH
                    addTextChangedListener(object : TextWatcher {
                        override fun afterTextChanged(s: Editable?) {
                            val matches = DepartureAlarmClient.searchStops(catalog, s?.toString().orEmpty())
                            if (matches.isNotEmpty() && s.toString().trim().length >= 1)
                                showPicker(this@apply, matches.map { it.name }) { index ->
                                    stop = matches.getOrNull(index) ?: return@showPicker
                                    setText(stop!!.name)
                                    line = ""
                                    time = ""
                                    loadBoard()
                                }
                        }
                        override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                        override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
                    })
                    setOnEditorActionListener { _, actionId, _ ->
                        if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                            val matches = DepartureAlarmClient.searchStops(catalog, text.toString())
                            showPicker(this, matches.map { it.name }) { index ->
                                stop = matches.getOrNull(index) ?: return@showPicker
                                setText(stop!!.name)
                                line = ""
                                time = ""
                                loadBoard()
                            }
                            true
                        } else false
                    }
                }
                addView(stopSearch)
                lineRow = pickerRow(R.string.alarm_line, 0).apply {
                    setOnClickListener { anchor ->
                        showPicker(anchor, board.map { it.line }.distinct().sorted()) { index ->
                            line = board.map { it.line }.distinct().sorted().getOrNull(index).orEmpty()
                            setText(line)
                            time = ""
                        }
                    }
                }
                addView(lineRow)
                timeRow = pickerRow(R.string.alarm_time, 0).apply {
                    setOnClickListener { anchor ->
                        val times = board.filter { it.line == line }.map { it.plannedTime }.distinct().sorted()
                        showPicker(anchor, times) { index ->
                            time = times.getOrNull(index).orEmpty()
                            setText(time)
                        }
                    }
                }
                addView(timeRow)
                addView(OutlinedTextView(context).apply {
                    setText(R.string.alarm_days)
                    setPadding(12.dpToPx(), 8.dpToPx(), 0, 0)
                })
                addView(LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    DAY_ORDER.forEach { day ->
                        addView(OutlinedTextView(context).apply {
                            text = dayLabel(day)
                            alpha = 1f
                            setPadding(8.dpToPx(), 4.dpToPx(), 8.dpToPx(), 4.dpToPx())
                            setOnClickListener {
                                if (selectedDays.contains(day)) selectedDays.remove(day) else selectedDays.add(day)
                                alpha = if (selectedDays.contains(day)) 1f else 0.4f
                            }
                        })
                    }
                })
            }
        },
        onAction = {
            val selected = stop
            if (selected == null || line.isEmpty() || time.isEmpty() || selectedDays.isEmpty()) {
                requireContext().showToast(R.string.alarm_empty)
                return@createDialog
            }
            val watched = WatchedDeparture(
                id = UUID.randomUUID().toString(),
                source = source,
                stopName = selected.name,
                lat = selected.lat,
                lon = selected.lon,
                line = line,
                direction = "",
                plannedTime = time,
                days = selectedDays.toSet(),
            )
            showConfirmDepartureDialog(watched)
        },
    )
    loadCatalog()
    dialog.showRespectingStatusBar()
}


private fun Fragment.showConfirmDepartureDialog(watched: WatchedDeparture) {
    val prefs = Prefs(requireContext())
    val days = DAY_ORDER.filter { watched.days.contains(it) }.joinToString(", ") { dayLabel(it) }
    val today = todayCalendarDay()
    val runsToday = if (watched.runsOn(today)) " ✓" else ""
    requireContext().createDialog(
        title = R.string.alarm_confirm_title,
        action = R.string.alarm_confirm,
        messageText = getString(R.string.alarm_time) + ": " + watched.plannedTime + runsToday +
            "\n" + watched.line + " › " + watched.direction + " · " + watched.stopName +
            "\n" + getString(R.string.alarm_days) + ": " + days,
        onAction = {
            prefs.setWatchedDepartures(prefs.getWatchedDepartures() + watched)
            showDepartureAlarmDialog()
        },
    ).showRespectingStatusBar()
}

fun dayLabel(calendarDay: Int): String {
    val labels = "MTWTFSS"
    val index = DAY_ORDER.indexOf(calendarDay)
    return labels.getOrNull(index)?.toString().orEmpty()
}

fun colorForStatus(status: AlarmStatus): Int = when (status) {
    AlarmStatus.NONE -> Color.GRAY
    AlarmStatus.ON_TIME -> Color.GREEN
    AlarmStatus.MINOR -> Color.parseColor("#FFA500")
    AlarmStatus.SEVERE -> Color.RED
}
