package me.ttdrp.tagwerk.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import me.ttdrp.tagwerk.R
import me.ttdrp.tagwerk.model.DayLog
import me.ttdrp.tagwerk.model.str

val MOOD_EMOJI = listOf("😣", "😕", "😐", "🙂", "😄")
private val MOOD_LABELS = listOf(R.string.checkin_mood_1, R.string.checkin_mood_2, R.string.checkin_mood_3, R.string.checkin_mood_4, R.string.checkin_mood_5)
private val ENERGY_LABELS = listOf(R.string.checkin_energy_1, R.string.checkin_energy_2, R.string.checkin_energy_3)

fun moodLabel(level: Int): String = str(MOOD_LABELS[level - 1])
fun energyLabel(level: Int): String = str(ENERGY_LABELS[level - 1])

/** Der freiwillige Schritt im Tagesabschluss. Ein zweites Antippen nimmt die Auswahl zurück. */
@Composable
fun CheckInStep(log: DayLog, onChange: (DayLog) -> Unit, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth()) {
        Text(str(R.string.checkin_title), style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.onBackground)
        Text(
            str(R.string.checkin_hint),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp),
        )
        SectionTitle(str(R.string.checkin_mood))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            MOOD_EMOJI.forEachIndexed { index, emoji ->
                val level = index + 1
                val selected = log.mood == level
                Box(
                    Modifier
                        .height(52.dp)
                        .weight(1f)
                        .padding(horizontal = 3.dp)
                        .clip(CircleShape)
                        .background(if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant)
                        .clickable(role = Role.RadioButton) { onChange(log.copy(mood = if (selected) null else level)) }
                        .semantics {
                            contentDescription = moodLabel(level)
                            this.selected = selected
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(emoji, fontSize = 24.sp)
                }
            }
        }
        SectionTitle(str(R.string.checkin_energy))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            (1..ENERGY_LABELS.size).forEach { level ->
                val selected = log.energy == level
                ChoicePill(energyLabel(level), selected, onClick = { onChange(log.copy(energy = if (selected) null else level)) })
            }
        }
        OutlinedTextField(
            value = log.note,
            onValueChange = { onChange(log.copy(note = it.replace('\n', ' '))) },
            singleLine = true,
            placeholder = { Text(str(R.string.checkin_note)) },
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 18.dp),
        )
    }
}
