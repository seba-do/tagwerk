package me.ttdrp.tagwerk.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import me.ttdrp.tagwerk.R
import me.ttdrp.tagwerk.model.AppState
import me.ttdrp.tagwerk.model.Insights
import me.ttdrp.tagwerk.model.shortDayName
import me.ttdrp.tagwerk.model.str
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Wochenrückblick ohne Wertung: was geplant war, was erledigt ist, wie es sich angefühlt hat. */
@Composable
fun InsightsScreen(state: AppState, modifier: Modifier, onClose: () -> Unit) {
    val today = LocalDate.now()
    var startValue by rememberSaveable { mutableLongStateOf(Insights.weekStart(today).toEpochDay()) }
    val start = LocalDate.ofEpochDay(startValue)
    val week = remember(state, startValue) { Insights.week(state, start, ZoneId.systemDefault()) }
    val canBack = start.minusWeeks(1) >= Insights.earliestWeek(today)
    val canForward = start < Insights.weekStart(today)
    val pattern = DateTimeFormatter.ofPattern(str(R.string.insights_range_pattern), Locale.getDefault())

    Column(
        modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surface)
                .statusBarsPadding()
                .padding(start = 25.dp, end = 16.dp, top = 22.dp, bottom = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            RoundIconButton(Icons.AutoMirrored.Filled.ArrowBack, str(R.string.back), onClose)
            Text(str(R.string.insights_title), style = MaterialTheme.typography.headlineLarge, color = MaterialTheme.colorScheme.onSurface)
        }
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.alpha(if (canBack) 1f else 0.3f)) {
                    RoundIconButton(Icons.AutoMirrored.Filled.KeyboardArrowLeft, str(R.string.cd_previous_week), { if (canBack) startValue -= 7 }, size = 38.dp)
                }
                Text(
                    str(R.string.insights_range, start.format(pattern), start.plusDays(6).format(pattern)),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f),
                )
                Box(Modifier.alpha(if (canForward) 1f else 0.3f)) {
                    RoundIconButton(Icons.AutoMirrored.Filled.KeyboardArrowRight, str(R.string.cd_next_week), { if (canForward) startValue += 7 }, size = 38.dp)
                }
            }

            InsightCard(str(R.string.insights_done_header), str(R.string.insights_done_summary, week.done, week.planned)) {
                DayBars(
                    values = week.days.map { it.done },
                    backdrop = week.days.map { it.planned },
                    labels = week.days.map { it.done.toString() + "/" + it.planned },
                    today = today,
                    days = week.days.map { it.day },
                )
            }

            InsightCard(
                str(R.string.insights_focus_header),
                if (week.focusMinutes == 0) str(R.string.insights_focus_none) else formatMinutes(week.focusMinutes),
            ) {
                if (week.focusMinutes > 0) {
                    DayBars(
                        values = week.days.map { it.focusMinutes },
                        backdrop = null,
                        labels = week.days.map { if (it.focusMinutes > 0) it.focusMinutes.toString() else "" },
                        today = today,
                        days = week.days.map { it.day },
                    )
                }
            }

            InsightCard(str(R.string.insights_mood_header), if (week.hasCheckIns) null else str(R.string.insights_mood_none)) {
                if (week.hasCheckIns) {
                    Row(Modifier.fillMaxWidth()) {
                        week.days.forEach { stat ->
                            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    stat.mood?.let { MOOD_EMOJI[it - 1] } ?: "·",
                                    fontSize = 22.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.semantics { contentDescription = stat.mood?.let(::moodLabel) ?: "" },
                                )
                                EnergyDots(stat.energy)
                                DayLabel(stat.day, today)
                            }
                        }
                    }
                }
            }

            InsightCard(str(R.string.insights_stuck_header), if (week.stuck.isEmpty()) str(R.string.insights_stuck_none) else str(R.string.insights_stuck_hint)) {
                week.stuck.forEach { task ->
                    Row(Modifier.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        EmojiBadge(task.emoji, task.tint, color = task.color)
                        Text(
                            task.title,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f).padding(horizontal = 10.dp),
                        )
                        Text(
                            str(R.string.leftover_stuck, task.carriedCount),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            val best = week.bestDaypart
            InsightCard(
                str(R.string.insights_best_header),
                if (best == null) str(R.string.insights_best_none) else str(R.string.insights_best, best.first.label, best.second),
            ) {
                if (best != null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier
                                .size(40.dp)
                                .background(daypartColor(best.first) ?: MaterialTheme.colorScheme.surfaceVariant, CircleShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(daypartIcon(best.first), contentDescription = null, tint = Color.White)
                        }
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}

/** Karte für den Abschluss am Sonntag. */
@Composable
fun InsightsTeaser(onOpen: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(MaterialTheme.colorScheme.surface)
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Text(str(R.string.insights_card_title), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
        Text(
            str(R.string.insights_card_text),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 2.dp, bottom = 8.dp),
        )
        PillLabel(str(R.string.insights_open), container = MaterialTheme.colorScheme.surfaceVariant, onClick = onOpen)
    }
}

@Composable
private fun InsightCard(title: String, subtitle: String?, content: @Composable ColumnScope.() -> Unit) {
    GroupCard {
        Column(Modifier.padding(horizontal = 18.dp, vertical = 16.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onBackground)
            if (subtitle != null) {
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 2.dp, bottom = 10.dp),
                )
            }
            content()
        }
    }
}

/** Sieben Säulen; [backdrop] zeichnet dahinter, was möglich gewesen wäre. */
@Composable
private fun DayBars(values: List<Int>, backdrop: List<Int>?, labels: List<String>, today: LocalDate, days: List<LocalDate>) {
    val max = maxOf(1, values.maxOrNull() ?: 0, backdrop?.maxOrNull() ?: 0)
    Row(Modifier.fillMaxWidth()) {
        values.forEachIndexed { index, value ->
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(labels[index], style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Box(Modifier.height(BAR_HEIGHT).width(18.dp), contentAlignment = Alignment.BottomCenter) {
                    backdrop?.get(index)?.takeIf { it > 0 }?.let { total ->
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .fillMaxHeight(total.toFloat() / max)
                                .clip(RoundedCornerShape(6.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant),
                        )
                    }
                    if (value > 0) {
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .fillMaxHeight(value.toFloat() / max)
                                .clip(RoundedCornerShape(6.dp))
                                .background(MaterialTheme.colorScheme.primary),
                        )
                    }
                }
                DayLabel(days[index], today)
            }
        }
    }
}

@Composable
private fun EnergyDots(level: Int?) {
    Row(Modifier.padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        repeat(3) { index ->
            Box(
                Modifier
                    .size(6.dp)
                    .background(
                        if (level != null && index < level) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.surfaceVariant,
                        CircleShape,
                    ),
            )
        }
    }
}

@Composable
private fun DayLabel(day: LocalDate, today: LocalDate) {
    Text(
        shortDayName(day.dayOfWeek.value),
        style = MaterialTheme.typography.labelMedium,
        color = if (day == today) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 4.dp),
    )
}

private val BAR_HEIGHT = 96.dp
