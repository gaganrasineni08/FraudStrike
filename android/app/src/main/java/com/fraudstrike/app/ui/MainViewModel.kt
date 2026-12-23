package com.fraudstrike.app.ui

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.fraudstrike.app.data.ApiException
import com.fraudstrike.app.data.CheckRequest
import com.fraudstrike.app.data.Classify
import com.fraudstrike.app.data.DeviceContextBody
import com.fraudstrike.app.data.HistoryItem
import com.fraudstrike.app.data.FraudStrikeApi
import com.fraudstrike.app.data.Store
import com.fraudstrike.app.data.Verdict
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.util.UUID

enum class Kind { MESSAGE, LINK, UPI }

sealed interface Screen {
    data object Home : Screen
    data class Input(val kind: Kind) : Screen
    data object Scan : Screen
    data object Result : Screen
    data object Settings : Screen
    data object History : Screen
}

sealed interface ResultState {
    val request: CheckRequest?
    data class Loading(override val request: CheckRequest, val deep: Boolean) : ResultState
    data class Done(override val request: CheckRequest?, val verdict: Verdict, val savedAt: Long? = null) : ResultState
    data class Failed(override val request: CheckRequest, val message: String) : ResultState
}

class MainViewModel(app: Application) : AndroidViewModel(app) {
    val store = Store(app)
    private val api = FraudStrikeApi { store.apiBase }

    var stack by mutableStateOf(listOf<Screen>(Screen.Home)); private set
    var result by mutableStateOf<ResultState?>(null); private set
    var history by mutableStateOf(store.history()); private set
    var online by mutableStateOf<Boolean?>(null); private set
    var deep by mutableStateOf(store.deepByDefault); private set
    var apiBase by mutableStateOf(store.apiBase); private set

    /** Set by the Activity: on-call / screen-recording flags at the moment of the check. */
    var deviceContext: () -> DeviceContextBody = { DeviceContextBody() }

    private var job: Job? = null
    private var statusJob: Job? = null

    val top: Screen get() = stack.last()

    fun go(screen: Screen) { stack = stack + screen }

    /** Bottom-bar destinations replace each other instead of piling up. */
    fun tab(screen: Screen) {
        stack = if (screen == Screen.Home) listOf(Screen.Home) else listOf(Screen.Home, screen)
        refreshStatus()
    }

    fun back(): Boolean {
        if (stack.size <= 1) return false
        if (top == Screen.Result) job?.cancel()
        stack = stack.dropLast(1)
        return true
    }

    fun home() { job?.cancel(); stack = listOf(Screen.Home); refreshStatus() }

    fun refreshStatus() {
        statusJob?.cancel()
        statusJob = viewModelScope.launch { online = api.isOnline() }
    }

    fun changeDeep(v: Boolean) { deep = v; store.deepByDefault = v }

    /** Returns false (and changes nothing) when [url] cannot be a server address. */
    fun setServer(url: String): Boolean {
        val clean = Classify.normalizeServer(url) ?: return false
        store.apiBase = clean
        apiBase = clean
        online = null
        refreshStatus()
        return true
    }

    fun remove(item: HistoryItem) { store.remove(item.id); history = store.history() }

    fun clearHistory() { store.clearHistory(); history = emptyList() }

    /** Shared / selected / scanned text from outside the app. */
    fun handleExternalText(text: String) {
        Classify.fromText(text)?.let(::handleExternal)
    }

    /** Text pasted inside the app: work out what it is, then check it. */
    fun check(text: String) { Classify.fromText(text)?.let(::check) }

    fun handleExternal(req: CheckRequest) {
        stack = listOf(Screen.Home)
        check(req)
    }

    fun check(req: CheckRequest) {
        job?.cancel()
        val useDeep = deep && req !is CheckRequest.Upi
        result = ResultState.Loading(req, useDeep)
        // Scanning leads straight to a result; going back should not reopen the camera.
        stack = stack.filterNot { it == Screen.Scan || it == Screen.Result } + Screen.Result
        job = viewModelScope.launch {
            result = try {
                val v = api.check(req, useDeep, store.sessionId, deviceContext())
                online = true
                save(req, v)
                ResultState.Done(req, v)
            } catch (e: ApiException) {
                online = !e.offline
                ResultState.Failed(req, e.message ?: "Something went wrong.")
            }
        }
    }

    fun retry() { result?.request?.let(::check) }

    fun open(item: HistoryItem) {
        val req = when (item.kind) {
            "link" -> item.target?.let { CheckRequest.Link(it) }
            "upi" -> item.target?.let { CheckRequest.Upi(it) }
            else -> null
        }
        result = ResultState.Done(req, item.verdict, savedAt = item.at)
        go(Screen.Result)
    }

    private fun save(req: CheckRequest, v: Verdict) {
        val (kind, target) = when (req) {
            is CheckRequest.Link -> "link" to req.url
            is CheckRequest.Upi -> "upi" to req.uri
            is CheckRequest.Message -> "message" to null
        }
        store.add(HistoryItem(UUID.randomUUID().toString(), kind, Classify.label(req, v),
            System.currentTimeMillis(), v, target))
        history = store.history()
    }
}
