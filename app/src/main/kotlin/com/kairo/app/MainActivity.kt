package com.kairo.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.kairo.app.model.FakeSimProfile
import com.kairo.app.model.FakeTelephonyManager
import com.kairo.app.model.ProfileStore
import com.kairo.app.shizuku.ShizukuGate
import com.kairo.app.shizuku.ShizukuState
import com.kairo.app.ui.ProfileEditorScreen
import com.kairo.app.ui.RealTelephonyScreen

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                AppRoot()
            }
        }
    }
}

@Composable
fun AppRoot() {
    var tab by remember { mutableIntStateOf(0) }
    val gate = remember { ShizukuGate() }

    DisposableEffect(Unit) {
        gate.init()
        onDispose { gate.destroy() }
    }

    Scaffold(
        topBar = {
            TabRow(selectedTabIndex = tab) {
                Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text("Dashboard") })
                Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text("Fake Profile") })
                Tab(selected = tab == 2, onClick = { tab = 2 }, text = { Text("Real Telephony") })
            }
        }
    ) { innerPadding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(12.dp)
        ) {
            when (tab) {
                0 -> DashboardScreen(gate)
                1 -> ProfileEditorScreen()
                2 -> RealTelephonyScreen()
            }
        }
    }
}

@Composable
fun DashboardScreen(gate: ShizukuGate) {
    val context = LocalContext.current
    var enabled by remember { mutableStateOf(ProfileStore.isEnabled(context)) }
    val profile = remember { ProfileStore.load(context) }

    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        ShizukuStatusCard(gate)

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Fake SIM (in-app override)", style = MaterialTheme.typography.titleMedium)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Active", Modifier.weight(1f))
                    Switch(checked = enabled, onCheckedChange = {
                        enabled = it
                        ProfileStore.setEnabled(context, it)
                    })
                }
                Text(
                    "This only changes what THIS app sees via FakeTelephonyManager. " +
                        "To fool another app, patch its smali with Kairo Patcher or patcher/patch_sim.py.",
                    style = MaterialTheme.typography.bodySmall
                )
                Button(onClick = {
                    val tm = context.getSystemService(android.content.Context.TELEPHONY_SERVICE) as android.telephony.TelephonyManager
                    val fake = FakeTelephonyManager(tm, profile, enabled)
                    val msg = "simState=${fake.simState}  hasIccCard=${fake.hasIccCard()}  " +
                        "operator=${fake.simOperatorName}  imsi=${fake.subscriberId}"
                    android.widget.Toast.makeText(context, msg, android.widget.Toast.LENGTH_LONG).show()
                }) {
                    Text("Test fake view")
                }
            }
        }
    }
}

@Composable
private fun ShizukuStatusCard(gate: ShizukuGate) {
    val context = LocalContext.current
    var state by remember { mutableStateOf(gate.state) }

    // Keep the UI in sync when the binder arrives/dies or permission changes,
    // even if that happens after first composition (gate.state is a plain var,
    // so without this callback the card would keep showing a stale state).
    DisposableEffect(gate) {
        gate.onStateChanged = { state = it }
        state = gate.state
        onDispose { gate.onStateChanged = null }
    }

    LaunchedEffect(Unit) {
        gate.updateState()
        state = gate.state
    }

    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Shizuku", style = MaterialTheme.typography.titleMedium)
            val label = when (state) {
                ShizukuState.NOT_RUNNING ->
                    "Not running — install & start Shizuku (or: adb shell shizuku_manager start)"
                ShizukuState.RUNNING_NO_PERM -> "Running — permission not granted"
                ShizukuState.RUNNING_PERM -> "Running — permission granted"
            }
            Text(label, style = MaterialTheme.typography.bodyMedium)
            if (state != ShizukuState.RUNNING_PERM) {
                Button(onClick = {
                    gate.requestPermission { granted ->
                        state = gate.state
                        if (!granted) {
                            val msg = if (gate.state == ShizukuState.NOT_RUNNING)
                                "Shizuku not running — start it first"
                            else
                                "Permission denied"
                            android.widget.Toast.makeText(context, msg, android.widget.Toast.LENGTH_SHORT).show()
                        }
                    }
                }) {
                    Text("Request Shizuku permission")
                }
            }
        }
    }
}
