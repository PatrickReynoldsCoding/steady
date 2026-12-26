package com.patrickreynolds.steady.wear

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.wear.compose.material.Chip
import androidx.wear.compose.material.ChipDefaults
import androidx.wear.compose.material.CompactChip
import androidx.wear.compose.material.MaterialTheme
import androidx.wear.compose.material.Text
import kotlinx.coroutines.delay
import java.time.Duration

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { WatchHome() }
    }

    override fun onResume() {
        super.onResume()
        // Monitoring was on but the service is gone (watch restarted, or Android stopped it):
        // opening the app starts it again.
        if (WatchPrefs.get(this).current.monitoring && !Live.heart.value.running && hasSensorPermission(this)) {
            HeartService.start(this)
        }
    }
}

fun hasSensorPermission(context: Context) =
    ContextCompat.checkSelfPermission(context, Manifest.permission.BODY_SENSORS) == PackageManager.PERMISSION_GRANTED

/** How long without a reading before the screen says so. */
private val STALE_MS = Duration.ofSeconds(30).toMillis()

@Composable
private fun WatchHome() {
    val context = LocalContext.current
    val prefs = remember { WatchPrefs.get(context) }
    val settings by prefs.settings.collectAsStateWithLifecycle()
    val live by Live.heart.collectAsStateWithLifecycle()

    // The screen re-checks every few seconds so a stale reading turns into "No reading".
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(5_000)
            now = System.currentTimeMillis()
        }
    }

    var refused by remember { mutableStateOf(false) }
    val askPermissions = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { granted ->
        refused = granted[Manifest.permission.BODY_SENSORS] != true
        if (!refused) {
            prefs.update { it.copy(monitoring = true) }
            HeartService.start(context)
        }
    }
    val start = {
        val wanted = buildList {
            add(Manifest.permission.BODY_SENSORS)
            if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
        }
        askPermissions.launch(wanted.toTypedArray())
    }

    WatchTheme(plain = settings.plain) {
        Column(
            modifier = Modifier.fillMaxSize().padding(horizontal = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            if (!live.running) {
                Text("Off", fontSize = 28.sp, fontWeight = FontWeight.Bold, color = mutedColor())
                Text(
                    text = if (refused) "Needs the sensor permission" else "Ceiling ${settings.ceiling}",
                    fontSize = if (refused) 15.sp else 18.sp,
                    color = mutedColor(),
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(10.dp))
                Chip(
                    label = { Text("Start", fontSize = 18.sp, fontWeight = FontWeight.Bold) },
                    onClick = start,
                    colors = ChipDefaults.primaryChipColors(),
                )
            } else {
                val fresh = now - live.atMs <= STALE_MS || live.atMs > now
                val state = if (fresh) live.state else HrState.NO_READING
                StateWord(state, live.note)
                Text(
                    text = if (fresh && live.bpm != null) "${live.bpm}" else "–",
                    fontSize = 56.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colors.onBackground,
                )
                Text(
                    text = "Ceiling ${settings.ceiling}" + if (live.quiet) " · quiet" else "",
                    fontSize = 16.sp,
                    color = mutedColor(),
                )
            }
            Spacer(Modifier.height(8.dp))
            CompactChip(
                label = { Text("Settings") },
                onClick = { context.startActivity(Intent(context, SettingsActivity::class.java)) },
                colors = ChipDefaults.secondaryChipColors(),
            )
        }
    }
}
