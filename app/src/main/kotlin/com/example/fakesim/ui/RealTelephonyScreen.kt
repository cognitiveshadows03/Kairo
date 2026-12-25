package com.example.fakesim.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.example.fakesim.telephony.HiddenTelephony
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun RealTelephonyScreen() {
    val context = LocalContext.current
    var info by remember { mutableStateOf<Map<String, String>?>(null) }
    var loading by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text("Real telephony (hidden APIs)", style = MaterialTheme.typography.titleMedium)
        Button(onClick = {
            loading = true
            scope.launch {
                val r = withContext(Dispatchers.IO) { HiddenTelephony.readReal(context) }
                info = r
                loading = false
            }
        }) { Text("Read real values") }

        if (loading) CircularProgressIndicator()

        info?.forEach { (k, v) ->
            Text("$k = $v", style = MaterialTheme.typography.bodySmall)
        }
    }
}
