package com.fraudstrike.app.data

import android.app.Activity
import android.content.Context
import android.media.AudioManager
import android.os.Build
import android.view.WindowManager
import java.util.function.Consumer

/**
 * On-device context the server uses for "is someone guiding you right now?" checks.
 * Nothing here leaves the phone except two true/false flags.
 */
class DeviceSignals(private val activity: Activity) {
    @Volatile var screenRecorded: Boolean = false
        private set

    private val callback = Consumer<Int> { state ->
        screenRecorded = state == WindowManager.SCREEN_RECORDING_STATE_VISIBLE
    }

    fun start() {
        if (Build.VERSION.SDK_INT >= 35) {
            runCatching {
                val initial = activity.windowManager.addScreenRecordingCallback(activity.mainExecutor, callback)
                callback.accept(initial)
            }
        }
    }

    fun stop() {
        if (Build.VERSION.SDK_INT >= 35) runCatching { activity.windowManager.removeScreenRecordingCallback(callback) }
    }

    fun onCall(): Boolean {
        val audio = activity.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        return audio.mode == AudioManager.MODE_IN_CALL || audio.mode == AudioManager.MODE_IN_COMMUNICATION
    }

    fun snapshot() = DeviceContextBody(onCall = onCall(), screenSharing = screenRecorded)
}
