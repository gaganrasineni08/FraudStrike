package com.fraudstrike.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import com.fraudstrike.app.data.CheckRequest
import com.fraudstrike.app.data.DeviceSignals
import com.fraudstrike.app.ui.MainViewModel
import com.fraudstrike.app.ui.FraudStrikeApp
import com.fraudstrike.app.ui.theme.FraudStrikeTheme

class MainActivity : ComponentActivity() {
    private val vm: MainViewModel by viewModels()
    private lateinit var device: DeviceSignals

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        device = DeviceSignals(this)
        vm.deviceContext = device::snapshot
        if (savedInstanceState == null) handle(intent)
        setContent { FraudStrikeTheme { FraudStrikeApp(vm) } }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    override fun onStart() { super.onStart(); device.start(); vm.refreshStatus() }
    override fun onStop() { device.stop(); super.onStop() }

    /** Entry points from other apps: share, text selection menu, and upi:// links / QR apps. */
    private fun handle(intent: Intent?) {
        when (intent?.action) {
            Intent.ACTION_SEND -> intent.getStringExtra(Intent.EXTRA_TEXT)?.let(vm::handleExternalText)
            Intent.ACTION_PROCESS_TEXT -> intent.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT)
                ?.toString()?.let(vm::handleExternalText)
            Intent.ACTION_VIEW -> intent.data?.takeIf { it.scheme.equals("upi", true) }?.let {
                vm.handleExternal(CheckRequest.Upi(it.toString(), fromIntent = true))
            }
        }
    }
}
