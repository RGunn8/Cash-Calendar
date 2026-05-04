package com.rgunn.lunchcashflow.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.rgunn.lunchcashflow.ui.util.DateFormat
import kotlinx.datetime.*

/**
 * Very small, cross-platform date picker (Compose Multiplatform).
 *
 * - No platform dependencies
 * - Works on Android/iOS/Desktop
 */
@Composable
fun DatePickerField(
    label: String,
    dateIso: String,
    onChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    var show by remember { mutableStateOf(false) }
    val selected = remember(dateIso) { runCatching { LocalDate.parse(dateIso) }.getOrNull() }
    val displayValue = remember(dateIso) { DateFormat.displayIso(dateIso) }

    OutlinedTextField(
        value = displayValue,
        onValueChange = { /* read-only (use picker) */ },
        label = { Text(label) },
        modifier = modifier.clickable(enabled = enabled) { show = true },
        singleLine = true,
        enabled = enabled,
        readOnly = true,
        trailingIcon = {
            TextButton(onClick = { if (enabled) show = true }, enabled = enabled) {
                Text("Pick")
            }
        }
    )

    if (show) {
        SimpleDatePickerDialog(
            initialDate = selected ?: todayLocalDate(),
            onDismiss = { show = false },
            onSelect = {
                onChange(it.toString())
                show = false
            }
        )
    }
}

@Composable
fun SimpleDatePickerDialog(
    initialDate: LocalDate,
    onDismiss: () -> Unit,
    onSelect: (LocalDate) -> Unit,
) {
    var visibleMonth by remember(initialDate) { mutableStateOf(MonthRef(initialDate.year, initialDate.monthNumber)) }

    val monthLabel = remember(visibleMonth) {
        val months = listOf(
            "January", "February", "March", "April", "May", "June",
            "July", "August", "September", "October", "November", "December"
        )
        "${months.getOrElse(visibleMonth.monthNumber - 1) { visibleMonth.monthNumber.toString() }} ${visibleMonth.year}"
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Select date") },
        text = {
            Column(Modifier.fillMaxWidth()) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = { visibleMonth = visibleMonth.prevMonth() }) { Text("←") }
                    Text(monthLabel, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    IconButton(onClick = { visibleMonth = visibleMonth.nextMonth() }) { Text("→") }
                }

                Spacer(Modifier.height(8.dp))
                WeekHeader()
                Spacer(Modifier.height(6.dp))

                MonthGrid(
                    month = visibleMonth,
                    onPick = onSelect,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )
}

@Composable
private fun WeekHeader() {
    val labels = listOf("Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat")
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        labels.forEach { lab ->
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                Text(lab, style = MaterialTheme.typography.caption, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun MonthGrid(
    month: MonthRef,
    onPick: (LocalDate) -> Unit,
) {
    val first = LocalDate(month.year, month.monthNumber, 1)
    val daysInMonth = daysInMonth(month.year, month.monthNumber)

    val firstDowIndex = sundayIndex(first.dayOfWeek)
    val totalCells = ((firstDowIndex + daysInMonth + 6) / 7) * 7

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        for (rowStart in 0 until totalCells step 7) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for (i in 0 until 7) {
                    val cell = rowStart + i
                    val dom = cell - firstDowIndex + 1
                    if (dom < 1 || dom > daysInMonth) {
                        Box(Modifier.weight(1f).aspectRatio(1f)) { }
                    } else {
                        val date = LocalDate(month.year, month.monthNumber, dom)
                        DayButton(
                            modifier = Modifier.weight(1f).aspectRatio(1f),
                            dayOfMonth = dom,
                            onClick = { onPick(date) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DayButton(
    modifier: Modifier,
    dayOfMonth: Int,
    onClick: () -> Unit,
) {
    Box(
        modifier
            .border(1.dp, MaterialTheme.colors.onSurface.copy(alpha = 0.08f), RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .background(Color.Transparent, RoundedCornerShape(8.dp)),
        contentAlignment = Alignment.Center
    ) {
        Text(dayOfMonth.toString(), style = MaterialTheme.typography.body2)
    }
}

private fun todayLocalDate(): LocalDate {
    val tz = TimeZone.currentSystemDefault()
    return Clock.System.todayIn(tz)
}

private fun sundayIndex(dow: DayOfWeek): Int = when (dow) {
    DayOfWeek.SUNDAY -> 0
    DayOfWeek.MONDAY -> 1
    DayOfWeek.TUESDAY -> 2
    DayOfWeek.WEDNESDAY -> 3
    DayOfWeek.THURSDAY -> 4
    DayOfWeek.FRIDAY -> 5
    DayOfWeek.SATURDAY -> 6
    else -> 0
}

private data class MonthRef(val year: Int, val monthNumber: Int) {
    fun nextMonth(): MonthRef {
        val n = monthNumber + 1
        return if (n <= 12) MonthRef(year, n) else MonthRef(year + 1, 1)
    }

    fun prevMonth(): MonthRef {
        val p = monthNumber - 1
        return if (p >= 1) MonthRef(year, p) else MonthRef(year - 1, 12)
    }
}

private fun daysInMonth(year: Int, monthNumber: Int): Int {
    // Simple, safe enough for modern years.
    val isLeap = (year % 4 == 0 && year % 100 != 0) || (year % 400 == 0)
    return when (monthNumber) {
        1, 3, 5, 7, 8, 10, 12 -> 31
        4, 6, 9, 11 -> 30
        2 -> if (isLeap) 29 else 28
        else -> 30
    }
}
