package com.habitmaker.app

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import java.time.LocalDate

internal fun streakLabel(streak: Int) =
    if (streak == 1) "1-day streak" else "$streak-day streak"

@Composable
internal fun LiveHistoryStrip(days: List<HistoryDay>, target: Int) {
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        days.forEach { day -> HistoryCell(day, target, 12.dp) }
    }
}

@Composable
internal fun LiveHabitHistory(
    habit: Habit,
    history: HabitHistoryData?,
    message: String?,
    busy: Boolean,
    onRefresh: () -> Unit,
    onLog: () -> Unit
) {
    DotCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(habit.name, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            if (history != null) {
                Text(streakLabel(history.streak), color = MaterialTheme.colorScheme.primary)
            }
            val progress = if (habit.unit == "done") {
                if (habit.complete) "Done today" else "Due today"
            } else "${habit.total} / ${habit.target} ${habit.unit}"
            Text(progress)
            DotProgress(
                progress = { (habit.total.toFloat() / habit.target).coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth()
            )
            if (history != null && history.days.isNotEmpty()) {
                val end = history.days.last().date
                val start = end.minusDays(41)
                val byDate = history.days.associateBy { it.date }
                Text("$start – $end", style = MaterialTheme.typography.bodySmall)
                repeat(6) { row ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                        repeat(7) { column ->
                            val day = start.plusDays((row * 7 + column).toLong())
                            HistoryCell(byDate[day], habit.target, 20.dp, today = day == end)
                        }
                    }
                }
                Text("Filled: done · Half: partial · Outline: no check-in",
                    style = MaterialTheme.typography.bodySmall)
            } else {
                Text(message ?: if (busy) "Loading history…" else "No check-ins to show yet.")
                TextButton(onClick = onRefresh, enabled = !busy) { Text("Refresh history") }
            }
        }
    }
    if (!habit.complete || habit.unit != "done") {
        DotButton(onClick = onLog, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
            Text(when {
                habit.unit == "done" -> "Mark done"
                habit.complete -> "Log more"
                else -> "Check in"
            })
        }
    }
}

@Composable
private fun HistoryCell(day: HistoryDay?, target: Int, sizeDp: Dp, today: Boolean = day?.date == LocalDate.now()) {
    val outline = MaterialTheme.colorScheme.outline
    val edge = if (today || (day != null && day.total < target)) {
        Modifier.dottedOutline(if (today) MaterialTheme.colorScheme.primary else outline, RoundedCornerShape(2.dp))
    } else Modifier
    val status = when {
        day == null -> "Before habit was created"
        day.total >= target -> "${day.date}, complete"
        day.total > 0 -> "${day.date}, ${day.total} of $target"
        today -> "${day.date}, due today"
        else -> "${day.date}, no check-in"
    }
    Canvas(Modifier.size(sizeDp).then(edge).semantics { contentDescription = status }) {
        when {
            day == null -> drawRect(outline.copy(alpha = 0.18f))
            day.total >= target -> drawRect(Signal)
            day.total > 0 -> {
                val inset = 2.dp.toPx()
                drawRect(Signal, Offset(inset, inset),
                    Size((size.width - inset * 2) / 2, size.height - inset * 2))
            }
        }
    }
}
