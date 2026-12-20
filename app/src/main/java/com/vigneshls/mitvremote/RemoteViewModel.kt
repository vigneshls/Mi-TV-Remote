package com.vigneshls.mitvremote

import android.app.Application
import android.os.Build
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.vigneshls.mitvremote.protocol.AdbLauncher
import com.vigneshls.mitvremote.protocol.AppNotInstalledException
import com.vigneshls.mitvremote.protocol.ClientIdentity
import com.vigneshls.mitvremote.protocol.NotPairedException
import com.vigneshls.mitvremote.protocol.PairingSession
import com.vigneshls.mitvremote.protocol.Remote
import com.vigneshls.mitvremote.protocol.RemoteSession
import com.vigneshls.mitvremote.protocol.TextInput
import com.vigneshls.mitvremote.protocol.TvCertificateChangedException
import com.vigneshls.mitvremote.protocol.WrongCodeException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

enum class Screen { SETUP, PAIRING, REMOTE }
enum class PairingStage { CONNECTING, WAITING_CODE, VERIFYING, FAILED }
enum class LinkState { CONNECTING, CONNECTED, OFFLINE }

data class UiState(
    val screen: Screen = Screen.SETUP,
    val discovered: List<DiscoveredTv> = emptyList(),
    val tv: SavedTv? = null,
    val pairingHost: String = "",
    val pairingName: String = "",
    val pairingStage: PairingStage = PairingStage.CONNECTING,
    val link: LinkState = LinkState.OFFLINE,
    val message: String? = null,
    val volume: String? = null,
    val shortcuts: List<AppShortcut> = AppShortcuts.defaults,
    /** Open apps over ADB instead of the remote protocol's app-launch message. */
    val useAdb: Boolean = false,
    val adbConnecting: Boolean = false,
    /** null until the TV has told us; false means its remote service can't open apps. */
    val tvSupportsAppLinks: Boolean? = null,
    val tvModel: String = "",
    /** A button whose app isn't on the TV; the UI offers to open its Play Store page. */
    val missingApp: AppShortcut? = null,
    /** Result of "Check TV apps": button label -> package found, or null if not installed. */
    val appCheck: List<Pair<String, String?>>? = null,
    val appCheckRunning: Boolean = false,
    /** Apps installed on the TV, for "Choose from TV". */
    val tvApps: List<String>? = null,
    val tvAppsLoading: Boolean = false,
)

@OptIn(ExperimentalCoroutinesApi::class)
class RemoteViewModel(app: Application) : AndroidViewModel(app) {
    private val ctx = app.applicationContext
    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state

    /** One thread for everything on the control connection, so key presses stay in order. */
    private val remoteDispatcher = Dispatchers.IO.limitedParallelism(1)
    private val identity by lazy { ClientIdentity.loadOrCreate(ctx.filesDir.resolve("identity")) }
    private val discovery = TvDiscovery(ctx) { list -> onDiscovered(list) }
    private val adb = AdbLauncher(ctx.filesDir.resolve("adb"))
    /** ADB work runs on its own thread so a slow TV prompt never blocks the remote keys. */
    private val adbDispatcher = Dispatchers.IO.limitedParallelism(1)

    @Volatile private var session: RemoteSession? = null
    private var pairing: PairingSession? = null
    private var connectJob: Job? = null
    private var foreground = false

    init {
        val tv = TvStore.load(ctx)
        _state.update { it.copy(tv = tv, screen = if (tv != null) Screen.REMOTE else Screen.SETUP, shortcuts = AppShortcuts.load(ctx), useAdb = LaunchSettings.useAdb(ctx)) }
    }

    // ---- lifecycle ----

    fun onForeground() {
        foreground = true
        discovery.start()
        if (_state.value.screen == Screen.REMOTE) connect()
    }

    fun onBackground() {
        foreground = false
        discovery.stop()
        connectJob?.cancel()
        closeSession()
        viewModelScope.launch(adbDispatcher) { adb.close() }
    }

    override fun onCleared() {
        adb.close()
        discovery.stop()
        closeSession()
        pairing?.close()
    }

    // ---- discovery & setup ----

    private fun onDiscovered(list: List<DiscoveredTv>) {
        _state.update { it.copy(discovered = list) }
        // If the TV got a new IP address from the router, follow it.
        val tv = _state.value.tv ?: return
        val match = list.firstOrNull { it.name == tv.name } ?: return
        if (match.host != tv.host) {
            val updated = tv.copy(host = match.host)
            TvStore.updateHost(ctx, match.host)
            _state.update { it.copy(tv = updated) }
            if (_state.value.screen == Screen.REMOTE && _state.value.link != LinkState.CONNECTED) connect()
        }
    }

    fun showSetup() {
        connectJob?.cancel()
        closeSession()
        _state.update { it.copy(screen = Screen.SETUP, message = null) }
    }

    fun backToRemote() {
        if (_state.value.tv == null) return
        _state.update { it.copy(screen = Screen.REMOTE, message = null) }
        connect()
    }

    fun forgetTv() {
        connectJob?.cancel()
        closeSession()
        TvStore.clear(ctx)
        _state.update { it.copy(tv = null, screen = Screen.SETUP, link = LinkState.OFFLINE, message = null, volume = null) }
    }

    // ---- pairing ----

    fun startPairing(host: String, name: String) {
        val h = host.trim()
        if (h.isEmpty()) return
        pairing?.close()
        connectJob?.cancel()
        closeSession()
        _state.update {
            it.copy(screen = Screen.PAIRING, pairingHost = h, pairingName = name.ifBlank { h }, pairingStage = PairingStage.CONNECTING, message = null)
        }
        viewModelScope.launch(Dispatchers.IO) {
            val p = PairingSession(h, identity, clientName = "Phone remote (${Build.MODEL})")
            pairing = p
            try {
                p.start()
                _state.update { it.copy(pairingStage = PairingStage.WAITING_CODE, message = null) }
            } catch (e: Exception) {
                p.close()
                _state.update { it.copy(pairingStage = PairingStage.FAILED, message = friendly(e)) }
            }
        }
    }

    fun submitCode(code: String) {
        val p = pairing ?: return
        val s = _state.value
        _state.update { it.copy(pairingStage = PairingStage.VERIFYING, message = null) }
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val fingerprint = p.finish(code)
                p.close()
                pairing = null
                val tv = SavedTv(s.pairingHost, s.pairingName, fingerprint)
                TvStore.save(ctx, tv)
                _state.update { it.copy(tv = tv, screen = Screen.REMOTE, message = "Paired with ${tv.name}") }
                connect()
            } catch (e: WrongCodeException) {
                if (e.sentToTv) {
                    // The TV rejected the code and ends that pairing attempt. Start a new one: it shows a new code.
                    _state.update { it.copy(message = "The TV didn't accept that code. A new code is coming up.") }
                    startPairing(s.pairingHost, s.pairingName)
                    _state.update { it.copy(message = "The TV didn't accept that code. Enter the new code on the TV.") }
                } else {
                    _state.update { it.copy(pairingStage = PairingStage.WAITING_CODE, message = e.message) }
                }
            } catch (e: Exception) {
                p.close()
                _state.update { it.copy(pairingStage = PairingStage.FAILED, message = friendly(e)) }
            }
        }
    }

    fun cancelPairing() {
        pairing?.close()
        pairing = null
        if (_state.value.tv != null) backToRemote() else _state.update { it.copy(screen = Screen.SETUP, message = null) }
    }

    // ---- remote connection ----

    fun connect() {
        val tv = _state.value.tv ?: return
        if (session?.isReady == true) {
            _state.update { it.copy(link = LinkState.CONNECTED) }
            return
        }
        if (connectJob?.isActive == true) return
        connectJob = viewModelScope.launch(remoteDispatcher) {
            var attempt = 0
            while (foreground && _state.value.screen == Screen.REMOTE) {
                val current = _state.value.tv ?: return@launch
                _state.update { it.copy(link = LinkState.CONNECTING) }
                try {
                    val s = RemoteSession(current.host, identity, current.certSha256, listener)
                    s.connect()
                    session = s
                    _state.update { it.copy(link = LinkState.CONNECTED, message = null, tvSupportsAppLinks = s.supportsAppLinks) }
                    return@launch
                } catch (e: NotPairedException) {
                    withContext(Dispatchers.Main) { startPairing(current.host, current.name) }
                    _state.update { it.copy(message = "The TV doesn't know this phone yet. Enter the code shown on the TV.") }
                    return@launch
                } catch (e: TvCertificateChangedException) {
                    _state.update { it.copy(link = LinkState.OFFLINE, message = e.message) }
                    withContext(Dispatchers.Main) { startPairing(current.host, current.name) }
                    return@launch
                } catch (e: Exception) {
                    attempt++
                    _state.update { it.copy(link = LinkState.OFFLINE, message = friendly(e)) }
                    if (attempt >= 3) return@launch
                    delay(2500L * attempt)
                }
            }
        }
    }

    private val listener = object : RemoteSession.Listener {
        override fun onReady(model: String, vendor: String) {
            _state.update { it.copy(tvModel = listOf(vendor, model).filter { s -> s.isNotBlank() }.joinToString(" ")) }
        }

        override fun onError(message: String) {
            viewModelScope.launch { onTvRejected() }
        }

        override fun onVolume(level: Int, max: Int, muted: Boolean) {
            _state.update { it.copy(volume = if (muted) "Muted" else "Volume $level / $max") }
        }

        override fun onDisconnected(error: Throwable?) {
            session = null
            _state.update { it.copy(link = LinkState.OFFLINE) }
            if (foreground) viewModelScope.launch { delay(1000); connect() }
        }
    }

    private fun closeSession() {
        session?.close()
        session = null
        _state.update { it.copy(link = LinkState.OFFLINE) }
    }

    fun sendKey(code: Int, direction: Remote.Direction = Remote.Direction.SHORT) = withSession { it.sendKey(code, direction) }

    fun launch(shortcut: AppShortcut) {
        val st = _state.value
        if (st.useAdb) {
            launchWithAdb(shortcut)
            return
        }
        if (st.tvSupportsAppLinks == false) {
            _state.update { it.copy(message = "Your TV's remote service can't open apps. Turn on \"Open apps with ADB\" in the menu.") }
            return
        }
        if (shortcut.link.isBlank()) {
            _state.update { it.copy(message = "${shortcut.label} has no app link set. Use Edit app buttons.") }
            return
        }
        pendingLaunch = PendingLaunch(shortcut, shortcut.launchCandidates(), 0)
        tryNextLaunch()
    }

    /** A normal-mode app launch in progress: if the TV rejects one link, the next is tried. */
    private data class PendingLaunch(val shortcut: AppShortcut, val candidates: List<String>, val index: Int, val sentAt: Long = 0)

    @Volatile private var pendingLaunch: PendingLaunch? = null

    private fun tryNextLaunch() {
        val p = pendingLaunch ?: return
        val link = p.candidates.getOrNull(p.index) ?: return
        pendingLaunch = p.copy(sentAt = System.currentTimeMillis())
        withSession {
            it.launchApp(link)
            if (p.index == 0) _state.update { s -> s.copy(message = "Opening ${p.shortcut.label}…") }
        }
    }

    /** Called when the TV answers a command with an error. */
    private fun onTvRejected() {
        val p = pendingLaunch
        if (p == null || System.currentTimeMillis() - p.sentAt > 4000) {
            _state.update { it.copy(message = "The TV refused the last command.") }
            return
        }
        if (p.index + 1 < p.candidates.size) {
            pendingLaunch = p.copy(index = p.index + 1)
            tryNextLaunch()
        } else {
            pendingLaunch = null
            _state.update {
                it.copy(message = "The TV refused to open ${p.shortcut.label} from the normal connection. Turn on \"Open apps with ADB\" in the menu (one-time setup on the TV), then tap it again.")
            }
        }
    }

    /**
     * Types [text] into the search box (or any text field) that's open on the TV, then presses
     * Enter if [pressEnter]. Uses ADB when it's on, otherwise keyboard key presses.
     */
    fun sendText(text: String, pressEnter: Boolean) {
        val t = text.trim()
        if (t.isEmpty()) return
        val st = _state.value
        val host = st.tv?.host
        if (st.useAdb && host != null && TextInput.adbInputTextCommand(t) != null) {
            viewModelScope.launch(adbDispatcher) {
                try {
                    adb.typeText(host, t, pressEnter)
                    _state.update { it.copy(message = "Typed \"$t\" on the TV") }
                } catch (e: Exception) {
                    withContext(Dispatchers.Main) { typeWithKeys(t, pressEnter) }
                }
            }
            return
        }
        typeWithKeys(t, pressEnter)
    }

    private fun typeWithKeys(text: String, pressEnter: Boolean) {
        val codes = TextInput.keyCodes(text)
        if (codes.isEmpty()) {
            _state.update { it.copy(message = "Only English letters and numbers can be typed on the TV.") }
            return
        }
        withSession { s ->
            for (code in codes) {
                s.sendKey(code)
                Thread.sleep(35) // give the TV app time to handle each key
            }
            if (pressEnter) s.sendKey(TextInput.KEYCODE_ENTER)
            val note = if (TextInput.fullyTypeable(text)) "" else " (letters it can't type were skipped)"
            _state.update { it.copy(message = "Typed \"$text\" on the TV$note") }
        }
    }

    fun backspace() = sendKey(TextInput.KEYCODE_DEL)

    fun showMessage(text: String) = _state.update { it.copy(message = text) }

    private fun launchWithAdb(shortcut: AppShortcut) {
        val host = _state.value.tv?.host ?: return
        _state.update { it.copy(message = "Opening ${shortcut.label}…") }
        viewModelScope.launch(adbDispatcher) {
            try {
                adb.launch(host, shortcut.pkg, shortcut.keywords)
            } catch (e: AppNotInstalledException) {
                _state.update { it.copy(missingApp = shortcut) }
            } catch (e: Exception) {
                _state.update { it.copy(message = friendly(e)) }
            }
        }
    }

    fun dismissMissingApp() = _state.update { it.copy(missingApp = null) }

    /** Opens the app's page in the TV's Play Store, so it can be installed with the TV remote. */
    fun openStorePage(shortcut: AppShortcut) {
        val host = _state.value.tv?.host ?: return
        _state.update { it.copy(missingApp = null) }
        viewModelScope.launch(adbDispatcher) {
            try {
                adb.openStorePage(host, shortcut.pkg)
                _state.update { it.copy(message = "Opened ${shortcut.label} in the TV's Play Store. Install it there, then tap the button again.") }
            } catch (e: Exception) {
                _state.update { it.copy(message = friendly(e)) }
            }
        }
    }

    /** Checks, for every app button, which app on the TV it would open. Needs ADB. */
    fun checkTvApps() {
        val host = _state.value.tv?.host ?: return
        if (!_state.value.useAdb) {
            _state.update { it.copy(message = "Turn on Open apps with ADB first. The check reads the TV's app list over ADB.") }
            return
        }
        _state.update { it.copy(appCheckRunning = true, appCheck = null) }
        viewModelScope.launch(adbDispatcher) {
            try {
                val shortcuts = _state.value.shortcuts
                val result = shortcuts.mapIndexed { i, s -> s.label to adb.resolve(host, s.pkg, s.keywords, refresh = i == 0) }
                _state.update { it.copy(appCheck = result, appCheckRunning = false) }
            } catch (e: Exception) {
                _state.update { it.copy(appCheckRunning = false, message = friendly(e)) }
            }
        }
    }

    fun closeAppCheck() = _state.update { it.copy(appCheck = null) }

    /** Loads the TV's apps so a button can be pointed at one of them. Needs ADB. */
    fun loadTvApps() {
        val host = _state.value.tv?.host ?: return
        if (!_state.value.useAdb) {
            _state.update { it.copy(message = "Turn on Open apps with ADB first, so the app can read the TV's app list.") }
            return
        }
        _state.update { it.copy(tvAppsLoading = true) }
        viewModelScope.launch(adbDispatcher) {
            try {
                val apps = adb.tvApps(host)
                _state.update { it.copy(tvApps = apps, tvAppsLoading = false) }
            } catch (e: Exception) {
                _state.update { it.copy(tvAppsLoading = false, message = friendly(e)) }
            }
        }
    }

    /** Turns ADB app launching on after checking that the TV accepts this phone (the TV asks once). */
    fun setUseAdb(on: Boolean) {
        if (!on) {
            LaunchSettings.setUseAdb(ctx, false)
            viewModelScope.launch(adbDispatcher) { adb.close() }
            _state.update { it.copy(useAdb = false, adbConnecting = false) }
            return
        }
        val host = _state.value.tv?.host ?: return
        _state.update { it.copy(adbConnecting = true, message = null) }
        viewModelScope.launch(adbDispatcher) {
            try {
                adb.connect(host)
                LaunchSettings.setUseAdb(ctx, true)
                _state.update { it.copy(useAdb = true, adbConnecting = false, message = "ADB connected. App buttons now open apps through ADB.") }
            } catch (e: Exception) {
                _state.update { it.copy(adbConnecting = false, message = friendly(e)) }
            }
        }
    }

    private fun withSession(action: (RemoteSession) -> Unit) {
        val s = session
        if (s == null || !s.isReady) {
            _state.update { it.copy(message = "Not connected to the TV. Reconnecting…") }
            connect()
            return
        }
        viewModelScope.launch(remoteDispatcher) {
            try {
                action(s)
            } catch (e: Exception) {
                s.close()
                session = null
                _state.update { it.copy(link = LinkState.OFFLINE, message = friendly(e)) }
                withContext(Dispatchers.Main) { connect() }
            }
        }
    }

    // ---- app buttons ----

    fun saveShortcuts(list: List<AppShortcut>) {
        AppShortcuts.save(ctx, list)
        _state.update { it.copy(shortcuts = AppShortcuts.load(ctx), useAdb = LaunchSettings.useAdb(ctx)) }
    }

    fun resetShortcuts() {
        AppShortcuts.reset(ctx)
        _state.update { it.copy(shortcuts = AppShortcuts.load(ctx), useAdb = LaunchSettings.useAdb(ctx)) }
    }

    fun clearMessage() = _state.update { it.copy(message = null) }

    private fun friendly(e: Throwable): String = when (e) {
        is SocketTimeoutException, is ConnectException, is NoRouteToHostException ->
            "Can't reach the TV. Check that the TV is on and the phone is on the same Wi-Fi."
        is UnknownHostException -> "That address isn't valid."
        else -> e.message ?: e.javaClass.simpleName
    }
}
