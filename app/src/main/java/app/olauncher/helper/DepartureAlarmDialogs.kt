package app.olauncher.helper

import android.graphics.Color
import android.text.InputType
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import androidx.fragment.app.Fragment
import app.olauncher.R
import app.olauncher.data.AlarmStatus
import app.olauncher.data.Constants
import app.olauncher.data.Prefs
import app.olauncher.data.WatchedDeparture
import app.olauncher.data.todayCalendarDay
import app.olauncher.ui.widget.OutlinedTextView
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
    val prefs = Prefs(requireContext())
    var source = Constants.ALARM_SOURCE_NAHSH
    val inputs = mutableMapOf<String, EditText>()
    val dayButtons = mutableMapOf<Int, TextView>()
    val selectedDays = DAY_ORDER.toMutableSet()
    var dialog: OlDialog? = null
    fun field(label: Int, hint: String, inputType: Int = InputType.TYPE_CLASS_TEXT): EditText =
        EditText(requireContext()).apply {
            this.hint = getString(label)
            this.inputType = inputType
            setSingleLine()
            inputs[hint] = this
        }
    dialog = requireContext().createDialog(
        title = R.string.alarm_add,
        action = R.string.alarm_confirm_title,
        content = { container ->
            LinearLayout(container.context).apply {
                orientation = LinearLayout.VERTICAL
                addView(OutlinedTextView(context).apply {
                    setText(R.string.alarm_source)
                    setOnClickListener { anchor ->
                        anchor.showPopupMenu(
                            configure = { menu ->
                                menu.add(0, 0, 0, R.string.alarm_source_nahsh)
                                menu.add(0, 1, 1, R.string.alarm_source_gtfsde)
                            },
                        ) { item ->
                            source = if (item.itemId == 1) Constants.ALARM_SOURCE_GTFSDE else Constants.ALARM_SOURCE_NAHSH
                            setText(if (item.itemId == 1) R.string.alarm_source_gtfsde else R.string.alarm_source_nahsh)
                            true
                        }
                    }
                    setText(R.string.alarm_source_nahsh)
                    setPadding(12.dpToPx(), 8.dpToPx(), 12.dpToPx(), 8.dpToPx())
                })
                addView(field(R.string.alarm_stop, "stop"))
                addView(field(R.string.alarm_lat, "lat", InputType.TYPE_NUMBER_FLAG_DECIMAL or InputType.TYPE_CLASS_NUMBER))
                addView(field(R.string.alarm_lon, "lon", InputType.TYPE_NUMBER_FLAG_DECIMAL or InputType.TYPE_CLASS_NUMBER))
                addView(field(R.string.alarm_line, "line"))
                addView(field(R.string.alarm_direction, "direction"))
                addView(field(R.string.alarm_time, "time", InputType.TYPE_CLASS_DATETIME))
                addView(OutlinedTextView(context).apply {
                    setText(R.string.alarm_days)
                    setPadding(12.dpToPx(), 8.dpToPx(), 0, 0)
                })
                addView(LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    DAY_ORDER.forEach { day ->
                        addView(OutlinedTextView(context).apply {
                            text = dayLabel(day)
                            val active = selectedDays.contains(day)
                            alpha = if (active) 1f else 0.4f
                            setPadding(8.dpToPx(), 4.dpToPx(), 8.dpToPx(), 4.dpToPx())
                            dayButtons[day] = this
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
            val stop = inputs["stop"]?.text?.toString()?.trim().orEmpty()
            val line = inputs["line"]?.text?.toString()?.trim().orEmpty()
            val direction = inputs["direction"]?.text?.toString()?.trim().orEmpty()
            val time = inputs["time"]?.text?.toString()?.trim().orEmpty()
            val lat = inputs["lat"]?.text?.toString()?.toDoubleOrNull()
            val lon = inputs["lon"]?.text?.toString()?.toDoubleOrNull()
            if (stop.isEmpty() || line.isEmpty() || time.isEmpty() || lat == null || lon == null || selectedDays.isEmpty()) {
                requireContext().showToast(R.string.alarm_empty)
                return@createDialog
            }
            val watched = WatchedDeparture(
                id = UUID.randomUUID().toString(),
                source = source,
                stopName = stop,
                lat = lat,
                lon = lon,
                line = line,
                direction = direction,
                plannedTime = time,
                days = selectedDays.toSet(),
            )
            showConfirmDepartureDialog(watched)
        },
    )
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
