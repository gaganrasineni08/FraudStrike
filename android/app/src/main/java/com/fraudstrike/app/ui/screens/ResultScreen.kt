package com.fraudstrike.app.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Badge
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.Help
import androidx.compose.material.icons.rounded.Phone
import androidx.compose.material.icons.rounded.Policy
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.Canvas
import androidx.compose.material.icons.rounded.CurrencyRupee
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Share
import androidx.compose.ui.graphics.drawscope.Stroke
import com.fraudstrike.app.Intents
import com.fraudstrike.app.data.CheckRequest
import com.fraudstrike.app.data.Classify
import com.fraudstrike.app.data.Decision
import com.fraudstrike.app.data.Evidence
import com.fraudstrike.app.data.Verdict
import com.fraudstrike.app.ui.MainViewModel
import com.fraudstrike.app.ui.ResultState
import com.fraudstrike.app.ui.Screen
import com.fraudstrike.app.ui.components.Dot
import com.fraudstrike.app.ui.components.SectionCard
import com.fraudstrike.app.ui.components.timeAgo
import com.fraudstrike.app.ui.theme.LocalDecisions
import com.fraudstrike.app.ui.theme.Overline
import kotlinx.coroutines.delay

@Composable
fun ResultScreen(vm: MainViewModel) {
    AnimatedContent(
        targetState = vm.result,
        contentKey = { it?.javaClass },
        transitionSpec = { fadeIn(tween(250)) togetherWith fadeOut(tween(150)) },
        label = "result",
    ) { state ->
        when (state) {
            is ResultState.Loading -> Loading(state) { vm.back() }
            is ResultState.Failed -> Failed(state.message, onRetry = vm::retry,
                onSettings = { vm.go(Screen.Settings) }, onBack = { vm.back() })
            is ResultState.Done -> Done(vm, state)
            null -> Box(Modifier.fillMaxSize())
        }
    }
}

// ---------------------------------------------------------------- loading

@Composable
private fun Loading(state: ResultState.Loading, onCancel: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val steps = buildList {
        when (state.request) {
            is CheckRequest.Message -> { add("Reading the message…"); add("Checking who sent it…"); add("Checking links inside…") }
            is CheckRequest.Link -> { add("Looking at the address…"); add("Comparing with official sites…") }
            is CheckRequest.Upi -> { add("Reading the payment…"); add("Checking who gets the money…") }
        }
        if (state.deep) { add("Following redirects safely…"); add("Checking domain age and certificate…") }
        add("Putting it together…")
    }
    var step by remember { mutableIntStateOf(0) }
    LaunchedEffect(state) { while (step < steps.lastIndex) { delay(1100); step++ } }
    val pulse by rememberInfiniteTransition(label = "pulse").animateFloat(
        0.92f, 1.06f, infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "scale")

    Column(
        Modifier.fillMaxSize().background(scheme.background).statusBarsPadding().navigationBarsPadding().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(Modifier.size(112.dp).scale(pulse).clip(CircleShape).background(scheme.primaryContainer),
            contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.Shield, null, Modifier.size(56.dp), tint = scheme.primary)
        }
        Spacer(Modifier.height(28.dp))
        Text("Checking", style = MaterialTheme.typography.headlineSmall)
        Spacer(Modifier.height(8.dp))
        AnimatedContent(steps[step], label = "step") {
            Text(it, style = MaterialTheme.typography.bodyLarge, color = scheme.onSurfaceVariant)
        }
        Spacer(Modifier.height(24.dp))
        LinearProgressIndicator(Modifier.width(180.dp).clip(RoundedCornerShape(50)))
        Spacer(Modifier.height(40.dp))
        TextButton(onClick = onCancel) { Text("Cancel") }
    }
}

// ---------------------------------------------------------------- failed

@Composable
private fun Failed(message: String, onRetry: () -> Unit, onSettings: () -> Unit, onBack: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Column(
        Modifier.fillMaxSize().background(scheme.background).statusBarsPadding().navigationBarsPadding().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(Icons.Rounded.CloudOff, null, Modifier.size(64.dp), tint = scheme.onSurfaceVariant)
        Spacer(Modifier.height(20.dp))
        Text("Couldn't finish the check", style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
        Spacer(Modifier.height(8.dp))
        Text(message, style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant, textAlign = TextAlign.Center)
        Spacer(Modifier.height(8.dp))
        Text("Until it's checked, treat it as unsafe: don't pay, don't share codes.",
            style = MaterialTheme.typography.bodyMedium, color = scheme.onSurface, textAlign = TextAlign.Center)
        Spacer(Modifier.height(28.dp))
        Button(onClick = onRetry, Modifier.fillMaxWidth().height(52.dp)) { Text("Try again") }
        Spacer(Modifier.height(8.dp))
        OutlinedButton(onClick = onSettings, Modifier.fillMaxWidth().height(52.dp)) { Text("Server settings") }
        TextButton(onClick = onBack) { Text("Back") }
    }
}

// ---------------------------------------------------------------- verdict

@Composable
private fun Done(vm: MainViewModel, state: ResultState.Done) {
    val v = state.verdict
    val style = LocalDecisions.current[v.decision]
    val scheme = MaterialTheme.colorScheme
    val ctx = LocalContext.current
    var confirm by remember { mutableStateOf(false) }
    val risky = v.decision == Decision.VERIFY || v.decision == Decision.BLOCK
    val req = state.request

    val scroll = rememberScrollState()
    Box(Modifier.fillMaxSize().background(scheme.background)) {
    Column(Modifier.fillMaxSize()) {
    Column(Modifier.weight(1f).verticalScroll(scroll)) {
        // ---- header
        Column(
            Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(bottomStart = 32.dp, bottomEnd = 32.dp))
                .background(style.container)
                .statusBarsPadding()
                .padding(start = 8.dp, end = 8.dp, top = 4.dp, bottom = 24.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { vm.back() }) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = style.onContainer) }
                Spacer(Modifier.weight(1f))
                IconButton(onClick = { vm.home() }) { Icon(Icons.Rounded.Close, "Done", tint = style.onContainer) }
            }
            Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                RiskDial(v.score, style)
                Spacer(Modifier.height(14.dp))
                Text(style.title, style = MaterialTheme.typography.headlineMedium, color = style.onContainer,
                    textAlign = TextAlign.Center)
                Spacer(Modifier.height(6.dp))
                Text(v.explanation.should, style = MaterialTheme.typography.bodyLarge,
                    color = style.onContainer.copy(alpha = 0.88f), textAlign = TextAlign.Center)
                state.savedAt?.let {
                    Spacer(Modifier.height(10.dp))
                    Text("Checked ${timeAgo(it)}", style = MaterialTheme.typography.labelMedium,
                        color = style.onContainer.copy(alpha = 0.7f))
                }
            }
        }

        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            if (req is CheckRequest.Upi) PaymentCard(Classify.parseUpi(req.uri))

            // ---- live context warnings (on a call / screen shared)
            v.signals.filter { it.source == "context" }.forEach {
                Surface(shape = MaterialTheme.shapes.large, color = LocalDecisions.current[Decision.BLOCK].container) {
                    Row(Modifier.padding(16.dp), verticalAlignment = Alignment.Top) {
                        Icon(if ("call" in it.code) Icons.Rounded.Phone else Icons.Rounded.WarningAmber, null,
                            tint = LocalDecisions.current[Decision.BLOCK].color)
                        Spacer(Modifier.width(12.dp))
                        Text(it.message, style = MaterialTheme.typography.bodyMedium,
                            color = LocalDecisions.current[Decision.BLOCK].onContainer)
                    }
                }
            }

            WhyCard(v)
            IdentityCard(v)
            DetailsCard(v)
            if (risky) ReportCard(onWarn = { Intents.shareWarning(ctx, Classify.warning(req, v)) })
            Text("FraudStrike gives advice, not a guarantee. When in doubt, contact the organisation through its official app or the number on your card.",
                style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp))
        }
    }
    // ---- what to do next: always on screen, however long the report is
    Surface(color = scheme.surfaceContainerLowest, shadowElevation = 8.dp) {
        Column(Modifier.navigationBarsPadding().padding(horizontal = 16.dp, vertical = 12.dp)) {
            Actions(req, risky, onPrimarySafe = { vm.home() }, onProceed = { req?.let { proceed(ctx, it) } },
                onRisky = { confirm = true }, onRecheck = if (state.savedAt != null && req != null) { { vm.check(req) } } else null)
        }
    }
    }
    com.fraudstrike.app.ui.components.StatusBarScrim(scroll.value > 500, scheme.background)
    }

    if (confirm && req != null) ProceedDialog(req, onDismiss = { confirm = false }) {
        confirm = false
        proceed(ctx, req)
    }
}

private fun proceed(ctx: android.content.Context, req: CheckRequest) = when (req) {
    is CheckRequest.Link -> Intents.openLink(ctx, req.url)
    is CheckRequest.Upi -> Intents.payWithUpiApp(ctx, req.uri)
    is CheckRequest.Message -> {}
}

/** Risk score as a dial around the verdict icon. */
@Composable
private fun RiskDial(score: Int, style: com.fraudstrike.app.ui.theme.DecisionStyle) {
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { shown = true }
    val progress by animateFloatAsState(if (shown) score / 100f else 0f, tween(900), label = "risk")
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(132.dp), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize().padding(6.dp)) {
                val stroke = Stroke(width = 10.dp.toPx(), cap = StrokeCap.Round)
                drawArc(style.onContainer.copy(alpha = 0.12f), 135f, 270f, false, style = stroke)
                if (progress > 0f) drawArc(style.color, 135f, 270f * progress, false, style = stroke)
            }
            Icon(style.icon, null, Modifier.size(60.dp), tint = style.color)
        }
        Text("Risk $score / 100", style = MaterialTheme.typography.labelLarge, color = style.onContainer)
    }
}

@Composable
private fun PaymentCard(d: Classify.UpiDetails) {
    val scheme = MaterialTheme.colorScheme
    SectionCard("Payment", Icons.Rounded.CurrencyRupee) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(d.name ?: "No name given", style = MaterialTheme.typography.titleMedium)
                Text(d.vpa ?: "No UPI ID", style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
            }
            d.amount?.let { Text("₹$it", style = MaterialTheme.typography.headlineSmall) }
        }
        d.note?.takeIf { it.isNotBlank() }?.let {
            Text("Note: $it", style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun Actions(
    req: CheckRequest?, risky: Boolean, onPrimarySafe: () -> Unit, onProceed: () -> Unit, onRisky: () -> Unit,
    onRecheck: (() -> Unit)?,
) {
    val upi = req is CheckRequest.Upi
    val canProceed = upi || req is CheckRequest.Link
    val big = Modifier.fillMaxWidth().height(54.dp)
    Column {
        if (!risky && canProceed) {
            Button(onClick = onProceed, big, shape = MaterialTheme.shapes.medium) {
                Text(if (upi) "Continue to payment" else "Open link", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.width(8.dp))
                Icon(Icons.AutoMirrored.Rounded.OpenInNew, null, Modifier.size(18.dp))
            }
        } else {
            Button(onClick = onPrimarySafe, big, shape = MaterialTheme.shapes.medium) {
                Text(if (!risky) "Done" else if (upi) "Don't pay" else "Got it, I won't continue",
                    style = MaterialTheme.typography.titleMedium)
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
            if (onRecheck != null) TextButton(onClick = onRecheck) { Text("Check again") }
            if (risky && canProceed) TextButton(onClick = onRisky) {
                Text(if (upi) "Pay anyway" else "Open anyway", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun WhyCard(v: Verdict) {
    val severityColor = mapOf(
        "critical" to LocalDecisions.current[Decision.BLOCK].color,
        "high" to LocalDecisions.current[Decision.VERIFY].color,
        "medium" to LocalDecisions.current[Decision.CAUTION].color,
        "low" to MaterialTheme.colorScheme.outline,
        "info" to LocalDecisions.current[Decision.ALLOW].color,
    )
    val bySeverity = v.signals.associate { it.message to it.severity }
    SectionCard("Why", Icons.Rounded.Policy) {
        val reasons = v.explanation.why
        var all by remember { mutableStateOf(false) }
        reasons.take(if (all) reasons.size else 3).forEach { reason ->
            Row(verticalAlignment = Alignment.Top) {
                Box(Modifier.padding(top = 7.dp)) {
                    Dot(severityColor[bySeverity[reason]] ?: LocalDecisions.current[v.decision].color)
                }
                Spacer(Modifier.width(12.dp))
                Text(reason, style = MaterialTheme.typography.bodyMedium)
            }
        }
        if (reasons.size > 3) TextButton(onClick = { all = !all }) {
            Text(if (all) "Show fewer" else "Show all ${reasons.size} reasons")
        }
    }
}

@Composable
private fun IdentityCard(v: Verdict) {
    val p = v.passport
    val scheme = MaterialTheme.colorScheme
    val d = LocalDecisions.current
    val (levelText, levelStyle) = when (p.level) {
        "verified" -> "Verified" to d[Decision.ALLOW]
        "partially_verified" -> "Partly verified" to d[Decision.CAUTION]
        "mismatch" -> "Doesn't match" to d[Decision.BLOCK]
        else -> "Not verified" to d[Decision.CAUTION]
    }
    SectionCard("Identity check", Icons.Rounded.Badge) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Claims to be", style = MaterialTheme.typography.labelMedium, color = scheme.onSurfaceVariant)
                Text(p.claimedEntity ?: "No known organisation", style = MaterialTheme.typography.titleMedium)
            }
            Surface(shape = RoundedCornerShape(50), color = levelStyle.container) {
                Text(levelText, style = MaterialTheme.typography.labelLarge, color = levelStyle.onContainer,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp))
            }
        }
        if (p.evidence.isNotEmpty()) {
            HorizontalDivider(color = scheme.outlineVariant)
            p.evidence.forEach { EvidenceRow(it) }
        }
    }
}

@Composable
private fun EvidenceRow(e: Evidence) {
    val d = LocalDecisions.current
    val (icon: ImageVector, tint) = when (e.status) {
        "match" -> Icons.Rounded.CheckCircle to d[Decision.ALLOW].color
        "mismatch" -> Icons.Rounded.Cancel to d[Decision.BLOCK].color
        else -> Icons.Rounded.Help to MaterialTheme.colorScheme.outline
    }
    val name = when (e.check) {
        "sender_id" -> "Sender"
        "link_domain" -> "Link"
        "website_domain" -> "Website"
        "certificate" -> "Certificate"
        "upi_id" -> "UPI ID"
        else -> e.check.replace('_', ' ').replaceFirstChar { it.uppercase() }
    }
    Row(verticalAlignment = Alignment.Top) {
        Icon(icon, null, Modifier.size(20.dp), tint = tint)
        Spacer(Modifier.width(12.dp))
        Column {
            Text("$name · ${e.value}", style = MaterialTheme.typography.labelLarge)
            Text(e.detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun DetailsCard(v: Verdict) {
    var open by remember { mutableStateOf(false) }
    val scheme = MaterialTheme.colorScheme
    SectionCard("Full report", Icons.Rounded.Description) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Who, where and what: the full breakdown.", style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant, modifier = Modifier.weight(1f))
            TextButton(onClick = { open = !open }) { Text(if (open) "Hide" else "Show") }
        }
        if (open) {
            listOf("Who" to v.explanation.who, "Where" to v.explanation.where, "What" to v.explanation.what,
                "Should you continue?" to v.explanation.should).forEach { (q, a) ->
                Column {
                    Text(q, style = MaterialTheme.typography.labelLarge, color = scheme.primary)
                    Text(a, style = MaterialTheme.typography.bodyMedium)
                }
            }
            v.chainId?.let {
                Text("Linked to an earlier check (chain $it)", style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun ReportCard(onWarn: () -> Unit) {
    val ctx = LocalContext.current
    SectionCard("Get help", Icons.Rounded.Flag) {
        Text("Lost money or shared details? Call the national cybercrime helpline right away — the sooner, the better the chance of stopping the transfer.",
            style = MaterialTheme.typography.bodyMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { Intents.dialHelpline(ctx) }, Modifier.weight(1f),
                colors = ButtonDefaults.buttonColors(containerColor = LocalDecisions.current[Decision.BLOCK].color)) {
                Icon(Icons.Rounded.Call, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Call 1930")
            }
            OutlinedButton(onClick = { Intents.openCybercrimePortal(ctx) }, Modifier.weight(1f)) { Text("Report online") }
        }
        TextButton(onClick = onWarn, Modifier.fillMaxWidth()) {
            Icon(Icons.Rounded.Share, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("Warn family and friends")
        }
    }
}

@Composable
private fun ProceedDialog(req: CheckRequest, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    var understood by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Rounded.WarningAmber, null) },
        title = { Text(if (req is CheckRequest.Upi) "Pay anyway?" else "Open anyway?") },
        text = {
            Column {
                Text("FraudStrike found strong warning signs. Scammers often create urgency — a real bank will never ask for your PIN or OTP.")
                Spacer(Modifier.height(12.dp))
                Row(Modifier.clip(MaterialTheme.shapes.small).clickable { understood = !understood },
                    verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(understood, { understood = it })
                    Text("I understand the risk", style = MaterialTheme.typography.bodyMedium)
                }
            }
        },
        confirmButton = { TextButton(onClick = onConfirm, enabled = understood) { Text("Continue") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
