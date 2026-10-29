package hk.hku.hopin.ui

import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import hk.hku.hopin.R
import hk.hku.hopin.domain.GoalSnapshot
import hk.hku.hopin.ui.components.currentLocale
import hk.hku.hopin.ui.theme.*
import java.time.*
import java.time.format.TextStyle
import java.time.temporal.TemporalAdjusters

@Composable
fun CalendarPeriod(snapshot: GoalSnapshot, date: LocalDate, today: LocalDate, mode: Int,
    onDate: (LocalDate) -> Unit, onMonth: (LocalDate) -> Unit) {
    val locale = currentLocale()
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = { onDate(when (mode) { 2 -> date.minusYears(1); 1 -> date.minusMonths(1); else -> date.minusWeeks(1) }) }) {
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, stringResource(R.string.calendar_previous_period))
        }
        Text(if (mode == 2) date.year.toString() else date.month.getDisplayName(TextStyle.FULL, locale) + " " + date.year,
            Modifier.weight(1f), textAlign = TextAlign.Center, fontWeight = FontWeight.SemiBold)
        IconButton(onClick = { onDate(when (mode) { 2 -> date.plusYears(1); 1 -> date.plusMonths(1); else -> date.plusWeeks(1) }) }) {
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, stringResource(R.string.calendar_next_period))
        }
    }
    if (mode == 2) {
        repeat(4) { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                repeat(3) { column ->
                    val month = LocalDate.of(date.year, row * 3 + column + 1, 1)
                    val summaries = remember(snapshot, month, today) { (0 until month.lengthOfMonth()).map { snapshot.calendarSummary(month.plusDays(it.toLong()), today) } }
                    val planned = summaries.sumOf { it.scheduled }
                    val completed = summaries.sumOf { it.completed }
                    Column(Modifier.weight(1f).padding(vertical = 4.dp).clip(RoundedCornerShape(12.dp))
                        .background(SoftPurple.copy(alpha = .4f)).clickable { onMonth(month) }.padding(8.dp)) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(month.month.getDisplayName(TextStyle.SHORT, locale), fontWeight = FontWeight.Bold, fontSize = 14.sp)
                            Text("$completed / $planned", fontWeight = FontWeight.Bold, fontSize = 20.sp, color = Plum, maxLines = 1)
                        }
                        Spacer(Modifier.height(6.dp))
                        LinearProgressIndicator(progress = { if (planned == 0) 0f else completed.toFloat() / planned }, modifier = Modifier.fillMaxWidth(), color = GoodGreen, trackColor = SoftPurple)
                    }
                }
            }
        }
    } else {
        val first = if (mode == 1) date.withDayOfMonth(1) else date
        val start = first.with(TemporalAdjusters.previousOrSame(DayOfWeek.SUNDAY))
        val weeks = if (mode == 1) (date.lengthOfMonth() + first.dayOfWeek.value % 7 + 6) / 7 else 1
        Row(Modifier.fillMaxWidth()) {
            repeat(7) { index -> Text(start.plusDays(index.toLong()).dayOfWeek.getDisplayName(TextStyle.NARROW, locale), Modifier.weight(1f), textAlign = TextAlign.Center, color = MutedPurple, fontSize = 12.sp) }
        }
        repeat(weeks) { week ->
            Row(Modifier.fillMaxWidth()) {
                repeat(7) { offset ->
                    val day = start.plusDays((week * 7 + offset).toLong())
                    val summary = remember(snapshot, day, today) { snapshot.calendarSummary(day, today) }
                    Column(Modifier.weight(1f).padding(2.dp).clip(RoundedCornerShape(12.dp))
                        .background(if (day == date) Color(0xFFFFF1D3) else Color.Transparent)
                        .border(if (day == today && day != date) 1.dp else 0.dp, if (day == today) MaterialTheme.colorScheme.primary else Color.Transparent, RoundedCornerShape(12.dp))
                        .clickable { onDate(day) }.padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(day.dayOfMonth.toString(), fontWeight = if (day == date) FontWeight.Bold else FontWeight.Normal,
                            color = if (mode == 1 && day.month != date.month) MutedPurple.copy(alpha = .5f) else Plum, fontSize = 15.sp)
                        Box(Modifier.height(14.dp), contentAlignment = Alignment.BottomCenter) {
                            Box(Modifier.size(6.dp).background(when { summary.completed > 0 -> GoodGreen; summary.scheduled > 0 -> ActiveGold; else -> Color.Transparent }, CircleShape))
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun CompletionChart(snapshot: GoalSnapshot, today: LocalDate) {
    val start = today.minusDays(6)
    val counts = remember(snapshot, start) { (0..6).map { offset -> snapshot.completions.count { it.occurrence.date == start.plusDays(offset.toLong()) } } }
    val maximum = counts.maxOrNull()?.coerceAtLeast(1) ?: 1
    Text(stringResource(R.string.calendar_recent_activity), style = MaterialTheme.typography.titleMedium)
    Row(Modifier.fillMaxWidth().height(90.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Bottom) {
        counts.forEachIndexed { index, count ->
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Bottom) {
                Text(count.toString(), fontSize = 11.sp, color = MutedPurple)
                Box(Modifier.fillMaxWidth().height((4 + 44 * count / maximum).dp).clip(RoundedCornerShape(5.dp)).background(if (count > 0) GoodGreen else SoftPurple))
                Text(start.plusDays(index.toLong()).dayOfWeek.getDisplayName(TextStyle.NARROW, currentLocale()), fontSize = 11.sp, color = MutedPurple)
            }
        }
    }
}
