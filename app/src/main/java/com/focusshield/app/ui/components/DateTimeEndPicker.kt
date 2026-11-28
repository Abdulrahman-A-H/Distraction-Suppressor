package com.focusshield.app.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun DateTimeEndPicker(
    selectedEndEpochMs: Long,
    onEndEpochMsChanged: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    var selectedPresetMinutes by remember { mutableStateOf<Int?>(60) }
    var showDatePicker by remember { mutableStateOf(false) }
    var showTimePicker by remember { mutableStateOf(false) }
    var pendingDateUtcMs by remember { mutableStateOf<Long?>(null) }

    val formattedEnd = remember(selectedEndEpochMs) {
        SimpleDateFormat("EEE, MMM dd • HH:mm", Locale.getDefault()).format(Date(selectedEndEpochMs))
    }

    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Quick Duration", style = MaterialTheme.typography.labelLarge)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(15 to "15m", 30 to "30m", 60 to "1h", 240 to "4h", 1440 to "24h").forEach { (mins, label) ->
                FilterChip(
                    selected = selectedPresetMinutes == mins,
                    onClick = {
                        selectedPresetMinutes = mins
                        onEndEpochMsChanged(System.currentTimeMillis() + mins * 60_000L)
                    },
                    label = { Text(label) }
                )
            }
        }

        OutlinedButton(
            onClick = { showDatePicker = true },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                if (selectedPresetMinutes == null) "Ends: $formattedEnd (Change)"
                else "Or Pick Exact Date & Time"
            )
        }

        Text(
            text = "Ends at: $formattedEnd",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.primary
        )
    }

    if (showDatePicker) {
        val todayUtcStart = remember {
            val cal = Calendar.getInstance()
            Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
                clear()
                set(cal.get(Calendar.YEAR), cal.get(Calendar.MONTH), cal.get(Calendar.DAY_OF_MONTH))
            }.timeInMillis
        }
        val datePickerState = rememberDatePickerState(
            initialSelectedDateMillis = todayUtcStart,
            selectableDates = object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long): Boolean {
                    return utcTimeMillis >= todayUtcStart
                }
            }
        )
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(onClick = {
                    pendingDateUtcMs = datePickerState.selectedDateMillis ?: todayUtcStart
                    showDatePicker = false
                    showTimePicker = true
                }) {
                    Text("Next: Time")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) {
                    Text("Cancel")
                }
            }
        ) {
            DatePicker(state = datePickerState)
        }
    }

    if (showTimePicker) {
        val nowCal = remember { Calendar.getInstance().apply { add(Calendar.MINUTE, 15) } }
        val timeState = rememberTimePickerState(
            initialHour = nowCal.get(Calendar.HOUR_OF_DAY),
            initialMinute = nowCal.get(Calendar.MINUTE),
            is24Hour = false
        )
        AlertDialog(
            onDismissRequest = { showTimePicker = false },
            title = { Text("Select End Time") },
            text = { TimePicker(state = timeState) },
            confirmButton = {
                TextButton(onClick = {
                    val utcCal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
                        timeInMillis = pendingDateUtcMs ?: System.currentTimeMillis()
                    }
                    val targetCal = Calendar.getInstance().apply {
                        set(Calendar.YEAR, utcCal.get(Calendar.YEAR))
                        set(Calendar.MONTH, utcCal.get(Calendar.MONTH))
                        set(Calendar.DAY_OF_MONTH, utcCal.get(Calendar.DAY_OF_MONTH))
                        set(Calendar.HOUR_OF_DAY, timeState.hour)
                        set(Calendar.MINUTE, timeState.minute)
                        set(Calendar.SECOND, 0)
                        set(Calendar.MILLISECOND, 0)
                    }
                    val now = System.currentTimeMillis()
                    val finalMs = if (targetCal.timeInMillis <= now) now + 60_000L else targetCal.timeInMillis
                    selectedPresetMinutes = null
                    onEndEpochMsChanged(finalMs)
                    showTimePicker = false
                }) {
                    Text("Confirm")
                }
            },
            dismissButton = {
                TextButton(onClick = { showTimePicker = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}
