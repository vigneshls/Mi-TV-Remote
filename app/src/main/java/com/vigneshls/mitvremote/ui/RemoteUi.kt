package com.vigneshls.mitvremote.ui

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vigneshls.mitvremote.*
import com.vigneshls.mitvremote.protocol.KeyCodes
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val RemoteColors = darkColorScheme(
    primary = Color(0xFFFF6900),
    onPrimary = Color.White,
    background = Color(0xFF121212),
    surface = Color(0xFF1C1C1E),
    surfaceVariant = Color(0xFF2C2C2E),
    onSurface = Color(0xFFF2F2F2),
    onSurfaceVariant = Color(0xFFBDBDBD),
)

@Composable
fun RemoteApp(vm: RemoteViewModel) {
    val state by vm.state.collectAsStateWithLifecycle()
    MaterialTheme(colorScheme = RemoteColors) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Box(Modifier.fillMaxSize().safeDrawingPadding()) {
                when (state.screen) {
                    Screen.SETUP -> SetupScreen(state, vm)
                    Screen.PAIRING -> PairingScreen(state, vm)
                    Screen.REMOTE -> RemoteScreen(state, vm)
                }
            }
        }
    }
}

// ---------------- Setup ----------------

@Composable
private fun SetupScreen(state: UiState, vm: RemoteViewModel) {
    var manualIp by rememberSaveable { mutableStateOf("") }
    BackHandler(enabled = state.tv != null) { vm.backToRemote() }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text("Connect to your Mi TV", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
        Text(
            "Keep the phone and the TV on the same Wi-Fi network and turn the TV on. Pick your TV below; a 6-character code will appear on the TV screen.",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
            Spacer(Modifier.width(10.dp))
            Text("Searching for TVs…", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        state.discovered.forEach { tv ->
            Card(
                Modifier.fillMaxWidth().clickable { vm.startPairing(tv.host, tv.name) },
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            ) {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Tv, null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(tv.name, fontWeight = FontWeight.Medium)
                        Text(tv.host, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Icon(Icons.Filled.ChevronRight, null)
                }
            }
        }
        HorizontalDivider()
        Text("TV not listed? Enter its IP address", fontWeight = FontWeight.Medium)
        Text(
            "On the TV: Settings > Network & Internet > your Wi-Fi network shows the IP address.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        OutlinedTextField(
            value = manualIp,
            onValueChange = { manualIp = it.trim() },
            label = { Text("TV IP address, e.g. 192.168.1.20") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go),
            keyboardActions = KeyboardActions(onGo = { vm.startPairing(manualIp, manualIp) }),
            modifier = Modifier.fillMaxWidth(),
        )
        Button(onClick = { vm.startPairing(manualIp, manualIp) }, enabled = manualIp.isNotBlank(), modifier = Modifier.fillMaxWidth()) {
            Text("Pair with this TV")
        }
        if (state.tv != null) {
            TextButton(onClick = { vm.backToRemote() }, modifier = Modifier.fillMaxWidth()) { Text("Back to ${state.tv.name}") }
        }
        state.message?.let { MessageText(it) }
        Spacer(Modifier.height(8.dp))
        Credit()
    }
}

// ---------------- Pairing ----------------

@Composable
private fun PairingScreen(state: UiState, vm: RemoteViewModel) {
    var code by rememberSaveable(state.pairingHost) { mutableStateOf("") }
    BackHandler { vm.cancelPairing() }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text("Pair with ${state.pairingName}", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
        when (state.pairingStage) {
            PairingStage.CONNECTING -> Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(12.dp))
                Text("Asking the TV for a pairing code…")
            }
            PairingStage.WAITING_CODE, PairingStage.VERIFYING -> {
                Text("Type the 6-character code shown on the TV screen. It uses the digits 0-9 and letters A-F.")
                OutlinedTextField(
                    value = code,
                    onValueChange = { v -> code = v.uppercase().filter { it.isDigit() || it in 'A'..'F' }.take(6) },
                    label = { Text("Code on TV") },
                    singleLine = true,
                    textStyle = LocalTextStyle.current.copy(fontSize = 28.sp, letterSpacing = 6.sp, textAlign = TextAlign.Center),
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters, keyboardType = KeyboardType.Ascii, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { if (code.length == 6) vm.submitCode(code) }),
                    modifier = Modifier.fillMaxWidth(),
                )
                Button(
                    onClick = { vm.submitCode(code) },
                    enabled = code.length == 6 && state.pairingStage == PairingStage.WAITING_CODE,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    if (state.pairingStage == PairingStage.VERIFYING) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = Color.White)
                    else Text("Pair")
                }
            }
            PairingStage.FAILED -> Button(onClick = { vm.startPairing(state.pairingHost, state.pairingName) }, modifier = Modifier.fillMaxWidth()) {
                Text("Try again")
            }
        }
        state.message?.let { MessageText(it) }
        TextButton(onClick = { vm.cancelPairing() }, modifier = Modifier.fillMaxWidth()) { Text("Cancel") }
    }
}

// ---------------- Remote ----------------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RemoteScreen(state: UiState, vm: RemoteViewModel) {
    var menuOpen by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf(false) }
    var confirmForget by remember { mutableStateOf(false) }
    var adbSetup by remember { mutableStateOf(false) }
    var keyboardOpen by remember { mutableStateOf(false) }
    var aboutOpen by remember { mutableStateOf(false) }
    var pickingFor by remember { mutableStateOf<String?>(null) }
    val speech = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val heard = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
        if (result.resultCode == Activity.RESULT_OK && !heard.isNullOrBlank()) vm.sendText(heard, pressEnter = true)
    }
    fun startVoice() {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-IN")
            .putExtra(RecognizerIntent.EXTRA_PROMPT, "Say what to search on the TV")
        try {
            speech.launch(intent)
        } catch (e: ActivityNotFoundException) {
            vm.showMessage("This phone has no voice typing. Install or update the Google app, or use the keyboard button.")
        }
    }
    val snackbar = remember { SnackbarHostState() }

    // While the ADB dialog is open it shows the message itself.
    LaunchedEffect(state.message, adbSetup) {
        if (!adbSetup) state.message?.let {
            snackbar.showSnackbar(it)
            vm.clearMessage()
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(state.tv?.name ?: "Mi TV", maxLines = 1, style = MaterialTheme.typography.titleMedium)
                        LinkBadge(state.link) { vm.connect() }
                    }
                },
                actions = {
                    IconButton(onClick = { menuOpen = true }) { Icon(Icons.Filled.MoreVert, "More") }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        DropdownMenuItem(
                            text = { Text(if (state.useAdb) "Open apps with ADB: On" else "Open apps with ADB: Off") },
                            onClick = { menuOpen = false; adbSetup = true },
                        )
                        DropdownMenuItem(text = { Text("Edit app buttons") }, onClick = { menuOpen = false; editing = true })
                        DropdownMenuItem(text = { Text("Check TV apps") }, onClick = { menuOpen = false; vm.checkTvApps() })
                        DropdownMenuItem(text = { Text("Connect to another TV") }, onClick = { menuOpen = false; vm.showSetup() })
                        DropdownMenuItem(text = { Text("Forget this TV") }, onClick = { menuOpen = false; confirmForget = true })
                        DropdownMenuItem(text = { Text("About") }, onClick = { menuOpen = false; aboutOpen = true })
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
    ) { pad ->
        Column(
            Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                RoundKey(Icons.Filled.PowerSettingsNew, "Power", tint = Color(0xFFFF453A)) { vm.sendKey(KeyCodes.POWER) }
                RoundKey(Icons.Filled.Input, "Input") { vm.sendKey(KeyCodes.TV_INPUT) }
                RoundKey(Icons.Filled.Settings, "Settings") { vm.sendKey(KeyCodes.SETTINGS) }
            }

            DPad(vm)

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                RoundKey(Icons.AutoMirrored.Filled.ArrowBack, "Back") { vm.sendKey(KeyCodes.BACK) }
                RoundKey(Icons.Filled.Home, "Home") { vm.sendKey(KeyCodes.HOME) }
                RoundKey(Icons.Filled.Menu, "Menu") { vm.sendKey(KeyCodes.MENU) }
            }

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    RoundKey(Icons.Filled.Add, "Volume up", repeat = true) { vm.sendKey(KeyCodes.VOLUME_UP) }
                    Text("VOL", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    RoundKey(Icons.Filled.Remove, "Volume down", repeat = true) { vm.sendKey(KeyCodes.VOLUME_DOWN) }
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    RoundKey(Icons.AutoMirrored.Filled.VolumeOff, "Mute") { vm.sendKey(KeyCodes.VOLUME_MUTE) }
                    Text(state.volume ?: " ", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    RoundKey(Icons.Filled.PlayArrow, "Play or pause") { vm.sendKey(KeyCodes.MEDIA_PLAY_PAUSE) }
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    RoundKey(Icons.Filled.FastRewind, "Rewind", repeat = true) { vm.sendKey(KeyCodes.MEDIA_REWIND) }
                    Text("SEEK", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    RoundKey(Icons.Filled.FastForward, "Fast forward", repeat = true) { vm.sendKey(KeyCodes.MEDIA_FAST_FORWARD) }
                }
            }

            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(onClick = { startVoice() }, modifier = Modifier.weight(1f).height(52.dp)) {
                        Icon(Icons.Filled.Mic, null)
                        Spacer(Modifier.width(8.dp))
                        Text("Voice search")
                    }
                    FilledTonalButton(onClick = { keyboardOpen = true }, modifier = Modifier.height(52.dp)) {
                        Icon(Icons.Filled.Keyboard, "Type on TV")
                    }
                    FilledTonalButton(onClick = { vm.backspace() }, modifier = Modifier.height(52.dp)) {
                        Icon(Icons.AutoMirrored.Filled.Backspace, "Delete a letter on TV")
                    }
                }
                Text(
                    "Open the search screen on the TV first (for example in YouTube), then speak or type here. Your words are typed into the TV's search box.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Text("Apps", Modifier.fillMaxWidth(), fontWeight = FontWeight.Medium)
            if (!state.useAdb) {
                Text(
                    if (state.tvSupportsAppLinks == false) "Your TV can't open apps from this remote's normal connection. Tap here to turn on Open apps with ADB."
                    else "If an app doesn't open, tap here to turn on Open apps with ADB.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.fillMaxWidth().clickable { adbSetup = true },
                )
            }
            state.shortcuts.chunked(3).forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    row.forEach { app -> AppTile(app, Modifier.weight(1f)) { vm.launch(app) } }
                    repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
            Spacer(Modifier.height(4.dp))
            Credit()
            Spacer(Modifier.height(12.dp))
        }
    }

    if (editing) EditAppsDialog(
        state.shortcuts,
        onSave = { vm.saveShortcuts(it); editing = false },
        onReset = { vm.resetShortcuts(); editing = false },
        onDismiss = { editing = false },
        onChooseFromTv = { id -> editing = false; pickingFor = id },
    )
    pickingFor?.let { id ->
        val target = state.shortcuts.firstOrNull { it.id == id }
        if (target != null) TvAppPicker(
            label = target.label,
            state = state,
            onLoad = { vm.loadTvApps() },
            onPick = { pkg ->
                vm.saveShortcuts(state.shortcuts.map { if (it.id == id) it.copy(pkg = pkg, link = pkg) else it })
                vm.showMessage("${target.label} now opens $pkg")
                pickingFor = null
            },
            onDismiss = { pickingFor = null },
        )
    }
    state.missingApp?.let { app ->
        AlertDialog(
            onDismissRequest = { vm.dismissMissingApp() },
            title = { Text("${app.label} isn't on your TV") },
            text = {
                Text(
                    "I looked for ${app.pkg} and similar names on the TV and didn't find it. You can open its page in the TV's Play Store and install it, or point this button at an app that is on the TV.",
                )
            },
            confirmButton = { TextButton(onClick = { vm.openStorePage(app) }) { Text("Open in TV Play Store") } },
            dismissButton = {
                Row {
                    TextButton(onClick = { vm.dismissMissingApp(); pickingFor = app.id }) { Text("Choose TV app") }
                    TextButton(onClick = { vm.dismissMissingApp() }) { Text("Cancel") }
                }
            },
        )
    }
    if (state.appCheckRunning || state.appCheck != null) AlertDialog(
        onDismissRequest = { vm.closeAppCheck() },
        title = { Text("Apps on your TV") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (state.appCheckRunning) Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(10.dp))
                    Text("Reading the TV's app list…")
                }
                state.appCheck?.forEach { (label, pkg) ->
                    Column {
                        Text(label, fontWeight = FontWeight.Medium)
                        Text(
                            pkg?.let { "Found: $it" } ?: "Not installed on the TV",
                            style = MaterialTheme.typography.bodySmall,
                            color = if (pkg != null) Color(0xFF30D158) else Color(0xFFFF9F0A),
                        )
                    }
                }
                if (state.appCheck?.any { it.second == null } == true) Text(
                    "For a missing app, tap its button to open its Play Store page on the TV, or use Edit app buttons > Choose from TV.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = { TextButton(onClick = { vm.closeAppCheck() }) { Text("OK") } },
    )
    if (aboutOpen) AlertDialog(
        onDismissRequest = { aboutOpen = false },
        title = { Text("MI-Remote") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Version ${com.vigneshls.mitvremote.BuildConfig.VERSION_NAME}")
                Text("Developed by Vigneshls", fontWeight = FontWeight.SemiBold)
                Text("A free phone remote for Xiaomi Mi TVs and other Android TVs. No ads, no tracking, no sign-in. It talks only to your TV on your home Wi-Fi.")
                Text(
                    "Voice search uses your phone's own voice typing service, which may process speech online.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    "Not made or endorsed by Xiaomi or Google.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = { TextButton(onClick = { aboutOpen = false }) { Text("OK") } },
    )
    if (keyboardOpen) TypeDialog(
        onSend = { text, enter -> vm.sendText(text, enter); keyboardOpen = false },
        onDismiss = { keyboardOpen = false },
    )
    if (adbSetup) AdbSetupDialog(
        state = state,
        onConnect = { vm.setUseAdb(true) },
        onTurnOff = { vm.setUseAdb(false); adbSetup = false },
        onDismiss = { adbSetup = false },
    )
    LaunchedEffect(state.useAdb) { if (state.useAdb) adbSetup = false }
    if (confirmForget) AlertDialog(
        onDismissRequest = { confirmForget = false },
        title = { Text("Forget ${state.tv?.name}?") },
        text = { Text("You'll need to pair again with the code on the TV.") },
        confirmButton = { TextButton(onClick = { confirmForget = false; vm.forgetTv() }) { Text("Forget") } },
        dismissButton = { TextButton(onClick = { confirmForget = false }) { Text("Keep") } },
    )
}

@Composable
private fun LinkBadge(link: LinkState, onRetry: () -> Unit) {
    val (color, text) = when (link) {
        LinkState.CONNECTED -> Color(0xFF30D158) to "Connected"
        LinkState.CONNECTING -> Color(0xFFFFD60A) to "Connecting…"
        LinkState.OFFLINE -> Color(0xFFFF453A) to "Offline · tap to reconnect"
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = if (link == LinkState.OFFLINE) Modifier.clickable(onClick = onRetry) else Modifier,
    ) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(color))
        Spacer(Modifier.width(6.dp))
        Text(text, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun DPad(vm: RemoteViewModel) {
    val size = 250.dp
    Box(
        Modifier.size(size).clip(CircleShape).background(MaterialTheme.colorScheme.surface),
        contentAlignment = Alignment.Center,
    ) {
        PressArea(Icons.Filled.KeyboardArrowUp, "Up", Modifier.align(Alignment.TopCenter).padding(top = 8.dp), repeat = true) { vm.sendKey(KeyCodes.DPAD_UP) }
        PressArea(Icons.Filled.KeyboardArrowDown, "Down", Modifier.align(Alignment.BottomCenter).padding(bottom = 8.dp), repeat = true) { vm.sendKey(KeyCodes.DPAD_DOWN) }
        PressArea(Icons.Filled.KeyboardArrowLeft, "Left", Modifier.align(Alignment.CenterStart).padding(start = 8.dp), repeat = true) { vm.sendKey(KeyCodes.DPAD_LEFT) }
        PressArea(Icons.Filled.KeyboardArrowRight, "Right", Modifier.align(Alignment.CenterEnd).padding(end = 8.dp), repeat = true) { vm.sendKey(KeyCodes.DPAD_RIGHT) }
        Box(
            Modifier.size(100.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant).pressable(false) { vm.sendKey(KeyCodes.DPAD_CENTER) },
            contentAlignment = Alignment.Center,
        ) { Text("OK", fontSize = 22.sp, fontWeight = FontWeight.Bold) }
    }
}

@Composable
private fun PressArea(icon: ImageVector, label: String, modifier: Modifier, repeat: Boolean, onPress: () -> Unit) {
    Box(modifier.size(64.dp).clip(CircleShape).pressable(repeat, onPress), contentAlignment = Alignment.Center) {
        Icon(icon, label, Modifier.size(40.dp))
    }
}

@Composable
private fun RoundKey(icon: ImageVector, label: String, tint: Color = MaterialTheme.colorScheme.onSurface, size: Dp = 60.dp, repeat: Boolean = false, onPress: () -> Unit) {
    Box(
        Modifier.size(size).clip(CircleShape).background(MaterialTheme.colorScheme.surface).pressable(repeat, onPress),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, label, tint = tint, modifier = Modifier.size(28.dp)) }
}

/** Sends once on touch; with [repeat], keeps sending while the finger stays down (for volume, D-pad, seek). */
@Composable
private fun Modifier.pressable(repeat: Boolean, onPress: () -> Unit): Modifier {
    val haptic = LocalHapticFeedback.current
    val currentOnPress by rememberUpdatedState(onPress)
    val scope = rememberCoroutineScope()
    return this.pointerInput(repeat) {
        detectTapGestures(onPress = {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            currentOnPress()
            if (repeat) {
                val job = scope.launch {
                    delay(450)
                    while (true) {
                        currentOnPress()
                        delay(130)
                    }
                }
                tryAwaitRelease()
                job.cancel()
            }
        })
    }
}

@Composable
private fun AppTile(app: AppShortcut, modifier: Modifier, onClick: () -> Unit) {
    val haptic = LocalHapticFeedback.current
    Box(
        modifier.height(64.dp).clip(RoundedCornerShape(14.dp)).background(Color(app.color))
            .clickable { haptic.performHapticFeedback(HapticFeedbackType.LongPress); onClick() },
        contentAlignment = Alignment.Center,
    ) {
        Text(app.label, color = Color.White, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, maxLines = 2, modifier = Modifier.padding(6.dp))
    }
}

@Composable
private fun EditAppsDialog(
    current: List<AppShortcut>,
    onSave: (List<AppShortcut>) -> Unit,
    onReset: () -> Unit,
    onDismiss: () -> Unit,
    onChooseFromTv: (String) -> Unit,
) {
    val edits = remember { current.map { mutableStateOf(it) } }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("App buttons") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "Normal mode sends an app link (like https://www.youtube.com) or a package name. ADB mode opens the package (like in.startv.hotstar); if that exact package isn't on the TV, it looks for a similar one.",
                    style = MaterialTheme.typography.bodySmall,
                )
                edits.forEach { st ->
                    val s = st.value
                    OutlinedTextField(s.label, { st.value = s.copy(label = it) }, label = { Text("Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(s.link, { st.value = s.copy(link = it) }, label = { Text("Link or package (normal mode)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(s.pkg, { st.value = s.copy(pkg = it) }, label = { Text("Package (ADB mode)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    TextButton(onClick = { onSave(edits.map { it.value }); onChooseFromTv(s.id) }) { Text("Choose from TV apps…") }
                    HorizontalDivider()
                }
            }
        },
        confirmButton = { TextButton(onClick = { onSave(edits.map { it.value }) }) { Text("Save") } },
        dismissButton = {
            Row {
                TextButton(onClick = onReset) { Text("Reset") }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        },
    )
}

@Composable
private fun TvAppPicker(label: String, state: UiState, onLoad: () -> Unit, onPick: (String) -> Unit, onDismiss: () -> Unit) {
    LaunchedEffect(Unit) { onLoad() }
    var filter by rememberSaveable { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("App for $label") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                when {
                    state.tvAppsLoading -> Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(10.dp))
                        Text("Reading the TV's app list…")
                    }
                    state.tvApps == null -> Text(state.message ?: "Turn on Open apps with ADB to see the TV's apps.")
                    else -> {
                        OutlinedTextField(filter, { filter = it }, label = { Text("Search, e.g. sun, zee, sony, jio") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        val shown = state.tvApps.filter { it.contains(filter.trim(), ignoreCase = true) }
                        Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
                            if (shown.isEmpty()) Text("No matching app on the TV.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                            shown.forEach { pkg ->
                                Text(
                                    pkg,
                                    modifier = Modifier.fillMaxWidth().clickable { onPick(pkg) }.padding(vertical = 10.dp),
                                )
                                HorizontalDivider()
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun TypeDialog(onSend: (String, Boolean) -> Unit, onDismiss: () -> Unit) {
    var text by rememberSaveable { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Type on the TV") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    label = { Text("Search text") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { onSend(text, true) }),
                    modifier = Modifier.fillMaxWidth(),
                )
                Text("English letters and numbers only.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        confirmButton = { TextButton(onClick = { onSend(text, true) }, enabled = text.isNotBlank()) { Text("Type and search") } },
        dismissButton = {
            Row {
                TextButton(onClick = { onSend(text, false) }, enabled = text.isNotBlank()) { Text("Type only") }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        },
    )
}

@Composable
private fun AdbSetupDialog(state: UiState, onConnect: () -> Unit, onTurnOff: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Open apps with ADB") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Some Mi TVs ignore the normal \"open app\" command. ADB opens apps directly. Set it up once on the TV:")
                Text("1. On the TV, open Settings > Device Preferences > About. Select Build 7 times until it says you're a developer.")
                Text("2. Go back to Device Preferences > Developer options and turn on USB debugging. If you also see Network debugging or ADB debugging, turn that on too.")
                Text("3. Tap Connect below. The TV asks \"Allow USB debugging?\". Tick Always allow from this computer, then press OK with the TV's own remote.")
                Text(
                    "Only allow this prompt when you've just tapped Connect. You can turn USB debugging off again in Developer options.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (state.adbConnecting) Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(10.dp))
                    Text("Waiting for you to press OK on the TV…")
                }
                state.message?.let { MessageText(it) }
            }
        },
        confirmButton = {
            if (state.useAdb) TextButton(onClick = onTurnOff) { Text("Turn off") }
            else TextButton(onClick = onConnect, enabled = !state.adbConnecting) { Text("Connect") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Close") } },
    )
}

@Composable
private fun Credit(modifier: Modifier = Modifier) {
    Text(
        "MI-Remote · Free and ad-free · Developed by Vigneshls",
        modifier = modifier.fillMaxWidth(),
        textAlign = TextAlign.Center,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun MessageText(text: String) {
    Text(text, color = Color(0xFFFF9F0A), style = MaterialTheme.typography.bodyMedium)
}
