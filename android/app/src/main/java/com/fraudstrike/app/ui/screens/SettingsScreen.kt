package com.fraudstrike.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.material3.AlertDialog
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import com.fraudstrike.app.BuildConfig
import com.fraudstrike.app.data.Store
import com.fraudstrike.app.data.Decision
import com.fraudstrike.app.ui.MainViewModel
import com.fraudstrike.app.ui.components.Dot
import com.fraudstrike.app.ui.components.SectionCard
import com.fraudstrike.app.ui.theme.LocalDecisions

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(vm: MainViewModel) {
    val scheme = MaterialTheme.colorScheme
    var server by rememberSaveable { mutableStateOf(vm.apiBase) }
    var invalid by rememberSaveable { mutableStateOf(false) }
    var confirmClear by rememberSaveable { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    fun save() {
        focus.clearFocus()
        invalid = !vm.setServer(server)
        if (!invalid) server = vm.apiBase
    }
    Scaffold(
        containerColor = scheme.background,
        topBar = {
            TopAppBar(title = { Text("Settings") },
                navigationIcon = { if (vm.stack.size > 2) IconButton(onClick = { vm.back() }) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") } },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = scheme.background))
        },
    ) { pad ->
        Column(
            Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(16.dp).navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            SectionCard("FraudStrike server", Icons.Rounded.Dns) {
                val d = LocalDecisions.current
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Dot(when (vm.online) { true -> d[Decision.ALLOW].color; false -> d[Decision.BLOCK].color; null -> d[Decision.CAUTION].color })
                    Spacer(Modifier.width(8.dp))
                    Text(when {
                        vm.apiBase.isEmpty() -> "Not set up"
                        vm.online == true -> "Connected"
                        vm.online == false -> "Not reachable"
                        else -> "Checking…"
                    },
                        style = MaterialTheme.typography.titleSmall)
                }
                OutlinedTextField(server, { server = it; invalid = false }, Modifier.fillMaxWidth(), label = { Text("Server address") },
                    placeholder = { Text("192.168.1.5:8077") }, singleLine = true, isError = invalid,
                    supportingText = if (invalid) { { Text("Enter an address like 192.168.1.5:8077") } } else null,
                    keyboardActions = KeyboardActions(onDone = { save() }), shape = MaterialTheme.shapes.medium,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { save() }) { Text("Save & test") }
                    if (Store.isEmulator) TextButton(onClick = { server = Store.EMULATOR_API; save() }) { Text("Use emulator default") }
                }
                Text("FraudStrike runs on your own computer. Start it there with --host 0.0.0.0, join the same Wi-Fi, " +
                    "then enter the computer's IP address followed by :8077.",
                    style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
            }
            SectionCard("Checks", Icons.Rounded.Tune) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Deep check by default", style = MaterialTheme.typography.titleSmall)
                        Text("Follow redirects and check domain age and certificates. Slower but catches more.",
                            style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
                    }
                    Switch(checked = vm.deep, onCheckedChange = vm::changeDeep)
                }
            }
            SectionCard("Privacy", Icons.Rounded.Lock) {
                Text("• Message text is sent to your FraudStrike server only to check it, and is never saved there or on this phone.\n" +
                    "• History on this phone keeps only the result and a short label (site name, sender or payee).\n" +
                    "• QR pictures are read on the phone.\n" +
                    "• On a call / screen-recording are sent as yes/no flags only.",
                    style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
                OutlinedButton(onClick = { confirmClear = true }, enabled = vm.history.isNotEmpty()) { Text("Clear history (${vm.history.size})") }
            }
            Text("FraudStrike ${BuildConfig.VERSION_NAME} · research prototype", style = MaterialTheme.typography.bodySmall,
                color = scheme.outline, modifier = Modifier.padding(4.dp))
        }
    }
    if (confirmClear) AlertDialog(
        onDismissRequest = { confirmClear = false },
        title = { Text("Clear history?") },
        text = { Text("This removes all ${vm.history.size} saved results from this phone. It can't be undone.") },
        confirmButton = { TextButton(onClick = { confirmClear = false; vm.clearHistory() }) { Text("Clear") } },
        dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Cancel") } },
    )
}
