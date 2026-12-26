package com.kairo.patcher

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.documentfile.provider.DocumentFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Kairo Patcher — standalone on-device port of patcher/patch_sim.py.
 *
 * Workflow: decode the target APK with apktool (on a PC), copy the decoded
 * folder to this phone, choose it as the input folder and an output folder
 * here, tap Patch — patched smali files land in the output folder with the
 * same relative layout. Then rebuild (apktool b) and sign (apksigner) the
 * APK on a PC, exactly as with the Python script. Choosing the input folder
 * as the output folder patches the files in place.
 */
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                PatcherRoot()
            }
        }
    }
}

@Composable
private fun PatcherRoot() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var inputUri by remember { mutableStateOf<Uri?>(null) }
    var outputUri by remember { mutableStateOf<Uri?>(null) }
    var busy by remember { mutableStateOf(false) }
    val log = remember { mutableStateListOf<String>() }

    // Fake SIM profile fields (defaults mirror patcher/default_profile.json).
    var simSerialNumber by remember { mutableStateOf("89012600000000000000") }
    var subscriberId by remember { mutableStateOf("310260000000000") }
    var line1Number by remember { mutableStateOf("+10000000000") }
    var mccMnc by remember { mutableStateOf("310260") }
    var operatorName by remember { mutableStateOf("Fake Carrier") }
    var countryIso by remember { mutableStateOf("us") }

    fun takeAccess(uri: Uri) {
        try {
            context.contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            )
        } catch (_: Throwable) {
            // Non-fatal: the picker grant still lasts for this session.
        }
    }

    val pickInput = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            takeAccess(uri)
            inputUri = uri
            log += "Input folder: ${displayName(context, uri)}"
        }
    }
    val pickOutput = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            takeAccess(uri)
            outputUri = uri
            log += "Output folder: ${displayName(context, uri)}"
        }
    }

    Scaffold { innerPadding ->
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(innerPadding)
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text("Kairo Patcher", style = MaterialTheme.typography.titleLarge)
            Text(
                "Patches a decoded APK's smali so the target app believes a SIM is " +
                    "present — the on-device version of patcher/patch_sim.py. Decode " +
                    "with apktool on a PC first, then pick that folder below.",
                style = MaterialTheme.typography.bodySmall
            )

            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Fake SIM profile", style = MaterialTheme.typography.titleMedium)
                    Field("SIM serial (ICCID)", simSerialNumber) { simSerialNumber = it }
                    Field("Subscriber ID (IMSI)", subscriberId) { subscriberId = it }
                    Field("Line 1 number (MSISDN)", line1Number) { line1Number = it }
                    Field("MCC+MNC (e.g. 310260)", mccMnc) { mccMnc = it }
                    Field("Operator name", operatorName) { operatorName = it }
                    Field("Country ISO (sim + network)", countryIso) { countryIso = it }
                }
            }

            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Folders", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Input: ${inputUri?.let { displayName(context, it) } ?: "(apktool decode folder)"}",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Button(onClick = { pickInput.launch(null) }, enabled = !busy) {
                        Text("Choose input folder")
                    }
                    Text(
                        "Output: ${outputUri?.let { displayName(context, it) } ?: "(patched smali goes here)"}",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Button(onClick = { pickOutput.launch(null) }, enabled = !busy) {
                        Text("Choose output folder")
                    }
                    Text(
                        "Tip: choose the same folder for input and output to patch in place.",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }

            Button(
                onClick = {
                    val inp = inputUri ?: return@Button
                    val out = outputUri ?: return@Button
                    val profile = SimProfile(
                        mccMnc = mccMnc,
                        operatorName = operatorName,
                        simCountryIso = countryIso,
                        subscriberId = subscriberId,
                        simSerialNumber = simSerialNumber,
                        line1Number = line1Number,
                        networkOperator = mccMnc,
                        networkOperatorName = operatorName,
                        networkCountryIso = countryIso
                    )
                    busy = true
                    log += "— patching started —"
                    scope.launch {
                        val result = withContext(Dispatchers.IO) {
                            runCatching { patchTree(context, inp, out, profile) }
                        }
                        result.fold(
                            onSuccess = { r ->
                                log += "Smali files scanned: ${r.filesScanned}"
                                log += "Files patched: ${r.filesPatched}"
                                if (r.totals.isEmpty()) {
                                    log += "(no matching call sites found — the app may read the SIM differently)"
                                } else {
                                    log += "Patch summary:"
                                    r.totals.forEach { (label, c) -> log += "  $label: $c site(s)" }
                                }
                                log += "Done. Rebuild + sign on a PC (apktool b, apksigner)."
                            },
                            onFailure = { e ->
                                log += "ERROR: ${e.message}"
                            }
                        )
                        busy = false
                    }
                },
                enabled = inputUri != null && outputUri != null && !busy,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(if (busy) "Patching…" else "Patch smali")
            }

            if (log.isNotEmpty()) {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(14.dp)) {
                        Text("Log", style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(6.dp))
                        Text(
                            log.joinToString("\n"),
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }
        }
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

private fun displayName(context: Context, uri: Uri): String =
    DocumentFile.fromTreeUri(context, uri)?.name ?: uri.lastPathSegment ?: uri.toString()

internal data class PatchRunResult(
    val filesScanned: Int,
    val filesPatched: Int,
    val totals: Map<String, Int>
)

/**
 * Walks every smali* root under [inputUri] (an apktool decode dir, or a smali
 * folder itself), applies [SimPatcher] to each .smali file and writes changed
 * files under [outputUri] preserving their relative paths. Files are read
 * fully into memory before writing, so input == output (in-place) is safe.
 */
internal fun patchTree(
    context: Context,
    inputUri: Uri,
    outputUri: Uri,
    profile: SimProfile
): PatchRunResult {
    val resolver = context.contentResolver
    val inRoot = DocumentFile.fromTreeUri(context, inputUri)
        ?: error("Cannot open input folder")
    val outRoot = DocumentFile.fromTreeUri(context, outputUri)
        ?: error("Cannot open output folder")

    val roots: List<DocumentFile> =
        if (inRoot.name?.startsWith("smali") == true) {
            listOf(inRoot)
        } else {
            inRoot.listFiles().filter {
                it.isDirectory && it.name?.startsWith("smali") == true
            }
        }
    require(roots.isNotEmpty()) {
        "No smali/ folders found under '${inRoot.name}'. Pick the apktool decode folder."
    }

    var filesScanned = 0
    var filesPatched = 0
    val totals = mutableMapOf<String, Int>()

    fun writeOut(relativePath: String, content: String) {
        val segments = relativePath.split("/")
        var dir = outRoot
        for (seg in segments.dropLast(1)) {
            dir = dir.findFile(seg) ?: dir.createDirectory(seg)
                ?: error("Cannot create folder '$seg' in output")
        }
        val fileName = segments.last()
        val target = dir.findFile(fileName) ?: dir.createFile("text/plain", fileName)
            ?: error("Cannot create file '$fileName' in output")
        resolver.openOutputStream(target.uri, "wt")?.use { out ->
            out.write(content.toByteArray(Charsets.UTF_8))
        } ?: error("Cannot open output file '$fileName' for writing")
    }

    fun walk(dir: DocumentFile, relativeDir: String) {
        for (child in dir.listFiles()) {
            val childName = child.name ?: continue
            if (child.isDirectory) {
                walk(child, "$relativeDir/$childName")
            } else if (childName.endsWith(".smali")) {
                filesScanned++
                val text = resolver.openInputStream(child.uri)?.bufferedReader(Charsets.UTF_8)
                    ?.use { it.readText() } ?: continue
                val (patched, counts) = SimPatcher.applyToText(text, profile)
                if (counts.isNotEmpty()) {
                    filesPatched++
                    counts.forEach { (label, c) -> totals[label] = (totals[label] ?: 0) + c }
                    writeOut("$relativeDir/$childName", patched)
                }
            }
        }
    }

    for (root in roots) {
        walk(root, root.name ?: "smali")
    }

    return PatchRunResult(filesScanned, filesPatched, totals)
}
