package com.fraudstrike.app

import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast

/** Hand-offs to other apps. FraudStrike never dials, pays or opens anything without the user tapping. */
object Intents {
    fun openLink(ctx: Context, url: String) {
        val full = if ("://" in url) url else "https://$url"
        start(ctx, Intent(Intent.ACTION_VIEW, Uri.parse(full)), "No browser found")
    }

    /** Re-open the payment in the user's UPI app, never in FraudStrike itself. */
    fun payWithUpiApp(ctx: Context, uri: String) {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(uri))
        val others = ctx.packageManager.queryIntentActivities(intent, 0)
            .filter { it.activityInfo.packageName != ctx.packageName }
        if (others.isEmpty()) {
            Toast.makeText(ctx, "No UPI app is installed on this phone", Toast.LENGTH_LONG).show()
            return
        }
        val chooser = Intent.createChooser(intent, "Pay with").apply {
            putExtra(Intent.EXTRA_EXCLUDE_COMPONENTS, arrayOf(ComponentName(ctx, MainActivity::class.java)))
        }
        start(ctx, chooser, "Could not open a UPI app")
    }

    /** Lets the user warn family or friends. The text never contains the original message. */
    fun shareWarning(ctx: Context, text: String) =
        start(ctx, Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain")
            .putExtra(Intent.EXTRA_TEXT, text), "Warn others"), "No app to share with")

    fun openAppSettings(ctx: Context) = start(ctx, Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
        Uri.fromParts("package", ctx.packageName, null)), "Could not open settings")

    /** Opens the dialer with 1930 filled in; the user presses call. */
    fun dialHelpline(ctx: Context) = start(ctx, Intent(Intent.ACTION_DIAL, Uri.parse("tel:1930")), "No phone app")

    fun openCybercrimePortal(ctx: Context) = openLink(ctx, "https://cybercrime.gov.in")

    private fun start(ctx: Context, intent: Intent, error: String) {
        try {
            ctx.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(ctx, error, Toast.LENGTH_SHORT).show()
        }
    }
}
