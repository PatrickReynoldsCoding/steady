package com.patrickreynolds.steady.wear

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.wear.compose.foundation.lazy.ScalingLazyColumn
import androidx.wear.compose.foundation.lazy.rememberScalingLazyListState
import androidx.wear.compose.material.Button
import androidx.wear.compose.material.ButtonDefaults
import androidx.wear.compose.material.Chip
import androidx.wear.compose.material.ChipDefaults
import androidx.wear.compose.material.ListHeader
import androidx.wear.compose.material.Switch
import androidx.wear.compose.material.Text
import androidx.wear.compose.material.ToggleChip

/** One scrolling list. Swipe right to go back (Wear OS does that for a separate activity). */
class SettingsActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { WatchSettingsScreen() }
    }
}

private const val QUIET_STEP = 30
private const val DAY_MINUTES = 24 * 60

private fun clock(minutes: Int) = "%02d:%02d".format(minutes / 60, minutes % 60)
private fun addMinutes(minutes: Int, delta: Int) = Math.floorMod(minutes + delta, DAY_MINUTES)

@Composable
private fun WatchSettingsScreen() {
    val context = LocalContext.current
    val prefs = remember { WatchPrefs.get(context) }
    val s by prefs.settings.collectAsStateWithLifecycle()
    val sleepHrv by Live.sleepHrv.collectAsStateWithLifecycle()
    val list = rememberScalingLazyListState()

    WatchTheme(plain = s.plain) {
        ScalingLazyColumn(modifier = Modifier.fillMaxWidth(), state = list) {
            item { ListHeader { Text("Settings") } }
            item {
                Stepper(
                    label = "Ceiling",
                    value = "${s.ceiling} bpm",
                    onMinus = { prefs.update { it.copy(ceiling = (it.ceiling - 1).coerceIn(WatchSettings.CEILING_RANGE)) } },
                    onPlus = { prefs.update { it.copy(ceiling = (it.ceiling + 1).coerceIn(WatchSettings.CEILING_RANGE)) } },
                )
            }
            item {
                ToggleChip(
                    checked = s.quietOn,
                    onCheckedChange = { on -> prefs.update { it.copy(quietOn = on) } },
                    label = { Text("Quiet hours") },
                    secondaryLabel = { Text("No buzz ${clock(s.quietStart)}–${clock(s.quietEnd)}") },
                    toggleControl = { Switch(checked = s.quietOn) },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (s.quietOn) {
                item {
                    Stepper(
                        label = "Quiet from",
                        value = clock(s.quietStart),
                        onMinus = { prefs.update { it.copy(quietStart = addMinutes(it.quietStart, -QUIET_STEP)) } },
                        onPlus = { prefs.update { it.copy(quietStart = addMinutes(it.quietStart, QUIET_STEP)) } },
                    )
                }
                item {
                    Stepper(
                        label = "Quiet until",
                        value = clock(s.quietEnd),
                        onMinus = { prefs.update { it.copy(quietEnd = addMinutes(it.quietEnd, -QUIET_STEP)) } },
                        onPlus = { prefs.update { it.copy(quietEnd = addMinutes(it.quietEnd, QUIET_STEP)) } },
                    )
                }
            }
            item {
                ToggleChip(
                    checked = s.plain,
                    onCheckedChange = { on -> prefs.update { it.copy(plain = on) } },
                    label = { Text("Black and white") },
                    toggleControl = { Switch(checked = s.plain) },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            item {
                ToggleChip(
                    checked = s.demo,
                    onCheckedChange = { on -> prefs.update { it.copy(demo = on) } },
                    label = { Text("Demo heart rate") },
                    secondaryLabel = { Text("Pretend, for trying") },
                    toggleControl = { Switch(checked = s.demo) },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (s.monitoring) {
                item {
                    Chip(
                        label = { Text("Sleep HRV") },
                        secondaryLabel = { Text(sleepHrv ?: "Starting…") },
                        onClick = {},
                        colors = ChipDefaults.secondaryChipColors(),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                item {
                    Chip(
                        label = { Text("Stop monitoring") },
                        onClick = {
                            prefs.update { it.copy(monitoring = false) }
                            HeartService.stop(context)
                        },
                        colors = ChipDefaults.secondaryChipColors(),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
}

/** A label, then − value + with big round buttons. */
@Composable
private fun Stepper(label: String, value: String, onMinus: () -> Unit, onPlus: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
        Text(label, fontSize = 15.sp, color = mutedColor())
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceEvenly,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Button(onClick = onMinus, modifier = Modifier.size(ButtonDefaults.SmallButtonSize)) { Text("−", fontSize = 22.sp) }
            Text(value, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            Button(onClick = onPlus, modifier = Modifier.size(ButtonDefaults.SmallButtonSize)) { Text("+", fontSize = 22.sp) }
        }
    }
}
