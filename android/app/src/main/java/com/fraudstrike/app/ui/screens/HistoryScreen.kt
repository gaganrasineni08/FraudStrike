package com.fraudstrike.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.fraudstrike.app.data.Decision
import com.fraudstrike.app.ui.MainViewModel

private enum class Filter(val label: String, val accepts: (Decision) -> Boolean) {
    ALL("All", { true }),
    RISKY("Risky", { it == Decision.BLOCK || it == Decision.VERIFY }),
    CAUTION("Caution", { it == Decision.CAUTION }),
    SAFE("Safe", { it == Decision.ALLOW }),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HistoryScreen(vm: MainViewModel) {
    val scheme = MaterialTheme.colorScheme
    var filter by rememberSaveable { mutableStateOf(Filter.ALL) }
    val shown = vm.history.filter { filter.accepts(it.verdict.decision) }
    Scaffold(
        containerColor = scheme.background,
        topBar = {
            TopAppBar(title = { Text("History") },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = scheme.background))
        },
    ) { pad ->
        Column(Modifier.fillMaxSize().padding(pad)) {
            if (vm.history.isNotEmpty()) {
                Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Filter.entries.forEach { f ->
                        FilterChip(selected = filter == f, onClick = { filter = f }, label = { Text(f.label) })
                    }
                }
            }
            if (shown.isEmpty()) {
                Column(Modifier.fillMaxSize().padding(40.dp), Arrangement.Center, Alignment.CenterHorizontally) {
                    Icon(Icons.Rounded.Shield, null, Modifier.size(56.dp), tint = scheme.outlineVariant)
                    Spacer(Modifier.height(16.dp))
                    Text(if (vm.history.isEmpty()) "No checks yet. Results you get will be listed here."
                        else "No ${filter.label.lowercase()} results.",
                        textAlign = TextAlign.Center, color = scheme.onSurfaceVariant)
                }
            } else {
                LazyColumn(Modifier.fillMaxSize()) {
                    items(shown, key = { it.id }) { item ->
                        Row(Modifier.animateItem(), verticalAlignment = Alignment.CenterVertically) {
                            HistoryRow(item, Modifier.weight(1f)) { vm.open(item) }
                            IconButton(onClick = { vm.remove(item) }, Modifier.padding(end = 8.dp)) {
                                Icon(Icons.Rounded.Delete, "Delete ${item.label}", tint = scheme.outline)
                            }
                        }
                    }
                }
            }
        }
    }
}
