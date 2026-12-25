package com.example.fakesim.ui

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.example.fakesim.model.FakeSimProfile
import com.example.fakesim.model.ProfileStore
import java.io.File

@Composable
fun ProfileEditorScreen() {
    val context = LocalContext.current
    var p by remember { mutableStateOf(ProfileStore.load(context)) }

    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text("Fake SIM Profile", style = MaterialTheme.typography.titleMedium)

        Field("MCC+MNC (e.g. 310260)", p.mccMnc) { p = p.copy(mccMnc = it) }
        Field("Operator name", p.operatorName) { p = p.copy(operatorName = it) }
        Field("SIM country ISO", p.simCountryIso) { p = p.copy(simCountryIso = it) }
        Field("Subscriber ID (IMSI)", p.subscriberId) { p = p.copy(subscriberId = it) }
        Field("SIM serial (ICCID)", p.simSerialNumber) { p = p.copy(simSerialNumber = it) }
        Field("Line 1 number (MSISDN)", p.line1Number) { p = p.copy(line1Number = it) }
        Field("Network operator (MCC+MNC)", p.networkOperator) { p = p.copy(networkOperator = it) }
        Field("Network operator name", p.networkOperatorName) { p = p.copy(networkOperatorName = it) }
        Field("Network country ISO", p.networkCountryIso) { p = p.copy(networkCountryIso = it) }

        Spacer(Modifier.height(8.dp))

        Button(onClick = {
            ProfileStore.save(context, p)
            Toast.makeText(context, "Profile saved", Toast.LENGTH_SHORT).show()
        }) { Text("Save profile") }

        Button(onClick = {
            val dir = context.getExternalFilesDir(null) ?: context.filesDir
            val f = File(dir, "fakesim_profile.json")
            f.writeText(p.toJson())
            Toast.makeText(context, "Exported: ${f.absolutePath}", Toast.LENGTH_LONG).show()
        }) { Text("Export JSON (for patcher)") }

        Button(onClick = {
            p = FakeSimProfile()
            ProfileStore.save(context, p)
            Toast.makeText(context, "Reset to default", Toast.LENGTH_SHORT).show()
        }) { Text("Reset to default") }
    }
}

@Composable
private fun Field(label: String, value: String, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        singleLine = true,
        modifier = Modifier.fillMaxWidth()
    )
}
