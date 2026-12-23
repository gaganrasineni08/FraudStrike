package com.fraudstrike.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Chat
import androidx.compose.material.icons.rounded.CurrencyRupee
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import android.widget.Toast
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.fraudstrike.app.data.HistoryItem
import com.fraudstrike.app.ui.Kind
import com.fraudstrike.app.ui.MainViewModel
import com.fraudstrike.app.ui.Screen
import com.fraudstrike.app.ui.components.DecisionPill
import com.fraudstrike.app.ui.components.Dot
import com.fraudstrike.app.ui.components.IconBadge
import com.fraudstrike.app.ui.components.timeAgo
import com.fraudstrike.app.ui.theme.LocalDecisions
import com.fraudstrike.app.ui.theme.Overline

@Composable
fun HomeScreen(vm: MainViewModel) {
    val scheme = MaterialTheme.colorScheme
    val list = androidx.compose.foundation.lazy.rememberLazyListState()
    Box(Modifier.fillMaxSize()) {
    LazyColumn(
        Modifier.fillMaxSize().background(scheme.background),
        state = list,
        contentPadding = PaddingValues(bottom = 32.dp),
    ) {
        item { Hero(vm) }
        item {
            Text("OR CHOOSE WHAT TO CHECK", style = Overline, color = scheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 20.dp, top = 24.dp, bottom = 12.dp))
            ActionGrid(vm)
        }
        item {
            Row(
                Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 28.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("RECENT CHECKS", style = Overline, color = scheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                if (vm.history.size > 4) TextButton(onClick = { vm.tab(Screen.History) }) { Text("See all") }
            }
        }
        if (vm.history.isEmpty()) {
            item {
                Text("Nothing checked yet. Results are kept only on this phone, and message text is never saved.",
                    style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp))
            }
        }
        items(vm.history.take(4), key = { it.id }) { HistoryRow(it) { vm.open(it) } }
        item { TipCard() }
    }
    com.fraudstrike.app.ui.components.StatusBarScrim(list.firstVisibleItemIndex > 0 || list.firstVisibleItemScrollOffset > 0, heroColors().last())
    }
}

@Composable
private fun heroColors(): List<Color> =
    if (MaterialTheme.colorScheme.background.red < 0.3f) listOf(Color(0xFF1B2A63), Color(0xFF13204A))
    else listOf(Color(0xFF1E3A8A), Color(0xFF2B4FB8))

@Composable
private fun Hero(vm: MainViewModel) {
    val scheme = MaterialTheme.colorScheme
    val gradient = heroColors()
    val ctx = LocalContext.current
    val clipboard = LocalClipboardManager.current
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(bottomStart = 32.dp, bottomEnd = 32.dp))
            .background(Brush.verticalGradient(gradient))
            .statusBarsPadding()
            .padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 24.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.Shield, null, tint = Color.White, modifier = Modifier.size(26.dp))
            Spacer(Modifier.width(8.dp))
            Text("FraudStrike", style = MaterialTheme.typography.titleLarge, color = Color.White, modifier = Modifier.weight(1f))
            StatusChip(vm.online, needsSetup = vm.apiBase.isEmpty()) { vm.tab(Screen.Settings) }
        }
        Spacer(Modifier.height(24.dp))
        Text("Check before\nyou act.", style = MaterialTheme.typography.headlineLarge, color = Color.White)
        Spacer(Modifier.height(8.dp))
        Text("Before you tap a link, pay, or share a code, let FraudStrike tell you who is really asking.",
            style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(alpha = 0.82f),
            modifier = Modifier.padding(end = 12.dp))
        Spacer(Modifier.height(20.dp))
        Button(
            onClick = {
                val copied = clipboard.getText()?.text.orEmpty()
                if (copied.isBlank()) {
                    Toast.makeText(ctx, "Nothing copied yet. Copy a message or link first.", Toast.LENGTH_LONG).show()
                } else vm.check(copied)
            },
            modifier = Modifier.fillMaxWidth().height(56.dp),
            shape = MaterialTheme.shapes.medium,
            colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color(0xFF1E3A8A)),
        ) {
            Icon(Icons.Rounded.ContentPaste, null)
            Spacer(Modifier.width(10.dp))
            Text("Paste & check", style = MaterialTheme.typography.titleMedium)
        }
        Spacer(Modifier.height(8.dp))
        Text("Works for any copied message, link or UPI code.",
            style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.82f))
    }
}

@Composable
private fun StatusChip(online: Boolean?, needsSetup: Boolean, onClick: () -> Unit) {
    val (color, text) = when {
        needsSetup -> Color(0xFFF5C451) to "Set up server"
        online == true -> Color(0xFF6DD69B) to "Ready"
        online == false -> Color(0xFFFF8A80) to "Offline · tap to fix"
        else -> Color(0xFFF5C451) to "Connecting…"
    }
    Row(
        Modifier.clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.14f))
            .clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Dot(color)
        Spacer(Modifier.width(8.dp))
        Text(text, style = MaterialTheme.typography.labelLarge, color = Color.White)
    }
}

private data class Action(val title: String, val subtitle: String, val icon: ImageVector, val onClick: () -> Unit)

@Composable
private fun ActionGrid(vm: MainViewModel) {
    val scheme = MaterialTheme.colorScheme
    val actions = listOf(
        Action("Message", "SMS, WhatsApp, email", Icons.AutoMirrored.Rounded.Chat) { vm.go(Screen.Input(Kind.MESSAGE)) },
        Action("Link", "Before you open it", Icons.Rounded.Link) { vm.go(Screen.Input(Kind.LINK)) },
        Action("Scan QR", "Payment or link QR", Icons.Rounded.QrCodeScanner) { vm.go(Screen.Scan) },
        Action("UPI payment", "UPI ID or pay link", Icons.Rounded.CurrencyRupee) { vm.go(Screen.Input(Kind.UPI)) },
    )
    val tints = listOf(
        scheme.primaryContainer to scheme.primary,
        scheme.secondaryContainer to scheme.secondary,
        scheme.tertiaryContainer to scheme.tertiary,
        LocalDecisions.current[com.fraudstrike.app.data.Decision.ALLOW].let { it.container to it.color },
    )
    Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        for (row in actions.indices.chunked(2)) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                for (i in row) {
                    val a = actions[i]
                    Surface(
                        onClick = a.onClick,
                        modifier = Modifier.weight(1f).height(124.dp),
                        shape = MaterialTheme.shapes.large,
                        color = scheme.surfaceContainerLowest,
                        border = androidx.compose.foundation.BorderStroke(1.dp, scheme.outlineVariant),
                    ) {
                        Column(Modifier.padding(16.dp)) {
                            IconBadge(a.icon, tints[i].first, tints[i].second)
                            Spacer(Modifier.weight(1f))
                            Text(a.title, style = MaterialTheme.typography.titleMedium, color = scheme.onSurface)
                            Text(a.subtitle, style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant,
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TipCard() {
    val scheme = MaterialTheme.colorScheme
    Surface(
        Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp).fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = scheme.surfaceContainer,
    ) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.TouchApp, null, tint = scheme.primary)
            Spacer(Modifier.width(12.dp))
            Text(
                "From any app: select text and tap “Check with FraudStrike”, or share a link to FraudStrike.",
                style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
fun HistoryRow(item: HistoryItem, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val icon = when (item.kind) {
        "link" -> Icons.Rounded.Link
        "upi" -> Icons.Rounded.CurrencyRupee
        else -> Icons.AutoMirrored.Rounded.Chat
    }
    Row(
        modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconBadge(icon, scheme.surfaceContainerHigh, scheme.onSurfaceVariant, size = 40)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(item.label, style = MaterialTheme.typography.bodyLarge, color = scheme.onSurface,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(timeAgo(item.at), style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(8.dp))
        DecisionPill(item.verdict.decision)
    }
}
