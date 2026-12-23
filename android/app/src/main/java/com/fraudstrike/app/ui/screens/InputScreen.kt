package com.fraudstrike.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import android.widget.Toast
import androidx.compose.material3.FilledTonalButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.fraudstrike.app.data.CheckRequest
import com.fraudstrike.app.data.Classify
import com.fraudstrike.app.ui.Kind
import com.fraudstrike.app.ui.MainViewModel

private data class Example(val label: String, val sender: String = "", val text: String)

private val EXAMPLES = mapOf(
    Kind.MESSAGE to listOf(
        Example("Fake KYC alert", "+919876543210",
            "Dear SBI customer, your account will be blocked today. Update KYC now: sbi-kyc-update.in/verify"),
        Example("Real bank OTP", "AX-HDFCBK",
            "123456 is your OTP for txn of Rs 500. Do not share OTP with anyone. -HDFC Bank"),
    ),
    Kind.LINK to listOf(
        Example("Lookalike bank", text = "http://hdfcbnak.com/login"),
        Example("Official SBI", text = "https://www.onlinesbi.sbi"),
    ),
    Kind.UPI to listOf(
        Example("Brand to personal ID", text = "upi://pay?pa=sbikyc.desk@ybl&pn=SBI%20KYC%20Cell&am=10"),
        Example("Local shop", text = "upi://pay?pa=ravistores@okaxis&pn=Ravi%20Stores&am=250"),
    ),
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun InputScreen(vm: MainViewModel, kind: Kind) {
    val scheme = MaterialTheme.colorScheme
    val clipboard = LocalClipboardManager.current
    val ctx = LocalContext.current
    fun paste(use: (String) -> Unit) {
        val copied = clipboard.getText()?.text.orEmpty()
        if (copied.isBlank()) Toast.makeText(ctx, "Nothing copied yet", Toast.LENGTH_SHORT).show() else use(copied)
    }
    var sender by rememberSaveable { mutableStateOf("") }
    var text by rememberSaveable { mutableStateOf("") }
    var upiMode by rememberSaveable { mutableIntStateOf(0) } // 0 = UPI ID, 1 = pay link
    var vpa by rememberSaveable { mutableStateOf("") }
    var payee by rememberSaveable { mutableStateOf("") }
    var amount by rememberSaveable { mutableStateOf("") }

    val title = when (kind) {
        Kind.MESSAGE -> "Check a message"
        Kind.LINK -> "Check a link"
        Kind.UPI -> "Check a payment"
    }
    val request: CheckRequest? = when (kind) {
        Kind.MESSAGE -> text.takeIf { it.isNotBlank() }?.let { CheckRequest.Message(sender, it) }
        Kind.LINK -> text.trim().takeIf { it.isNotBlank() }?.let { CheckRequest.Link(it) }
        Kind.UPI -> if (upiMode == 1) text.trim().takeIf { it.startsWith("upi:", true) }?.let { CheckRequest.Upi(it) }
                    else vpa.trim().takeIf { '@' in it }?.let { CheckRequest.Upi(Classify.buildUpi(it, payee, amount)) }
    }

    Scaffold(
        containerColor = scheme.background,
        topBar = {
            TopAppBar(
                title = { Text(title) },
                navigationIcon = { IconButton(onClick = { vm.back() }) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") } },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = scheme.background),
            )
        },
        bottomBar = {
            Surface(color = scheme.background) {
                Column(Modifier.navigationBarsPadding().imePadding().padding(16.dp)) {
                    if (kind != Kind.UPI) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = 8.dp)) {
                            Column(Modifier.weight(1f)) {
                                Text("Deep check", style = MaterialTheme.typography.titleSmall)
                                Text("Follows links and checks the site's age · a few seconds",
                                    style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
                            }
                            Switch(checked = vm.deep, onCheckedChange = vm::changeDeep)
                        }
                    }
                    Button(
                        onClick = { request?.let(vm::check) },
                        enabled = request != null,
                        modifier = Modifier.fillMaxWidth().height(56.dp),
                        shape = MaterialTheme.shapes.medium,
                    ) {
                        Icon(Icons.Rounded.Search, null)
                        Spacer(Modifier.width(8.dp))
                        Text("Check now", style = MaterialTheme.typography.titleMedium)
                    }
                }
            }
        },
    ) { pad ->
        Column(
            Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            when (kind) {
                Kind.MESSAGE -> {
                    Hint("Paste the whole message. Include the sender name or number if you can — it helps tell a real bank from a fake.")
                    OutlinedTextField(sender, { sender = it }, Modifier.fillMaxWidth(),
                        label = { Text("Sender (optional)") }, placeholder = { Text("e.g. AX-HDFCBK or +91 98765 43210") },
                        singleLine = true, shape = MaterialTheme.shapes.medium)
                    OutlinedTextField(text, { text = it }, Modifier.fillMaxWidth().heightIn(min = 180.dp),
                        label = { Text("Message") }, shape = MaterialTheme.shapes.medium)
                    FieldActions(text, onPaste = { paste { text = it } }, onClear = { text = "" })
                }
                Kind.LINK -> {
                    Hint("Paste the link before you open it. FraudStrike follows short links and redirects safely on the server, not on your phone.")
                    OutlinedTextField(text, { text = it }, Modifier.fillMaxWidth(),
                        label = { Text("Link") }, placeholder = { Text("https://…") }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                        shape = MaterialTheme.shapes.medium)
                    FieldActions(text, onPaste = { paste { text = it.trim() } }, onClear = { text = "" })
                }
                Kind.UPI -> {
                    Hint("Check who will really get the money before you enter your UPI PIN. Remember: you never need a PIN to receive money.")
                    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                        listOf("UPI ID", "Payment link").forEachIndexed { i, label ->
                            SegmentedButton(selected = upiMode == i, onClick = { upiMode = i },
                                shape = SegmentedButtonDefaults.itemShape(i, 2)) { Text(label) }
                        }
                    }
                    if (upiMode == 0) {
                        OutlinedTextField(vpa, { vpa = it }, Modifier.fillMaxWidth(), label = { Text("UPI ID") },
                            isError = vpa.isNotBlank() && request == null,
                            supportingText = if (vpa.isNotBlank() && request == null) {
                                { Text("A UPI ID looks like name@bank") }
                            } else null,
                            placeholder = { Text("name@bank") }, singleLine = true, shape = MaterialTheme.shapes.medium,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email))
                        OutlinedTextField(payee, { payee = it }, Modifier.fillMaxWidth(), label = { Text("Name shown (optional)") },
                            singleLine = true, shape = MaterialTheme.shapes.medium)
                        OutlinedTextField(amount, { amount = it.filter { c -> c.isDigit() || c == '.' } }, Modifier.fillMaxWidth(),
                            label = { Text("Amount (optional)") }, prefix = { Text("₹ ") }, singleLine = true,
                            shape = MaterialTheme.shapes.medium,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                    } else {
                        OutlinedTextField(text, { text = it }, Modifier.fillMaxWidth(), label = { Text("Payment link") },
                            placeholder = { Text("upi://pay?pa=…") }, shape = MaterialTheme.shapes.medium,
                            isError = text.isNotBlank() && request == null,
                            supportingText = if (text.isNotBlank() && request == null) {
                                { Text("A payment link starts with upi://") }
                            } else null)
                        FieldActions(text, onPaste = { paste { text = it.trim() } }, onClear = { text = "" })
                    }
                }
            }

            Text("Try an example", style = MaterialTheme.typography.labelLarge, color = scheme.onSurfaceVariant)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                EXAMPLES.getValue(kind).forEach { ex ->
                    SuggestionChip(onClick = {
                        sender = ex.sender; text = ex.text
                        if (kind == Kind.UPI) upiMode = 1
                    }, label = { Text(ex.label) })
                }
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
private fun Hint(text: String) {
    val scheme = MaterialTheme.colorScheme
    Surface(shape = MaterialTheme.shapes.medium, color = scheme.primaryContainer.copy(alpha = 0.55f)) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.Top) {
            Icon(Icons.Rounded.Lightbulb, null, Modifier.size(18.dp), tint = scheme.primary)
            Spacer(Modifier.width(10.dp))
            Text(text, style = MaterialTheme.typography.bodySmall, color = scheme.onPrimaryContainer)
        }
    }
}

/** Paste / Clear, kept outside the text box so they never cover what was typed. */
@Composable
private fun FieldActions(value: String, onPaste: () -> Unit, onClear: () -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilledTonalButton(onClick = onPaste) {
            Icon(Icons.Rounded.ContentPaste, null, Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("Paste")
        }
        if (value.isNotEmpty()) TextButton(onClick = onClear) { Text("Clear") }
    }
}
