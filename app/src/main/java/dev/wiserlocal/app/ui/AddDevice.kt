package dev.wiserlocal.app.ui

import android.content.Context
import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import dev.wiserlocal.app.InstallCode
import dev.wiserlocal.app.InstallCodeQr
import dev.wiserlocal.app.R
import kotlinx.coroutines.delay

/**
 * A kind of device that can be added, with the steps to join it. The steps are our own
 * wording of what the devices need. [installCode]: it has a QR code (address and install code)
 * the hub can use to let only that device join, as the official app does for these devices.
 */
data class DeviceKind(
    val id: String,
    val title: String,
    @DrawableRes val icon: Int,
    /** What to do before opening the hub, or null. */
    val before: String?,
    /** How to put the device into pairing mode once the hub is waiting. */
    val join: String,
    /** What to do once it has joined, or null. */
    val after: String?,
    val installCode: Boolean,
)

private const val PAIR_SECONDS = 120

val DEVICE_KINDS: List<Pair<String, List<DeviceKind>>> = listOf(
    "Heating" to listOf(
        DeviceKind(
            "roomstat", "Room thermostat", R.drawable.ic_dev_thermostat,
            null,
            "Put the batteries in the thermostat and follow the steps on its screen to join it.",
            "Mount the thermostat on the wall, or stand it on its desk stand.",
            installCode = false,
        ),
        DeviceKind(
            "itrv", "Radiator thermostat", R.drawable.ic_dev_valve,
            null,
            "Put the batteries in, then turn the cap towards + until the light in the middle flashes green.",
            "1. Fit the right adaptor for your radiator valve (see the installation guide).\n" +
                "2. Screw the radiator thermostat onto the adaptor.\n" +
                "3. Turn the cap towards − and hold it for 2 seconds. It calibrates itself to the valve.",
            installCode = true,
        ),
        DeviceKind(
            "ufh", "Underfloor heating controller", R.drawable.moment_icon_24,
            "Check the controller is wired and powered.",
            "Hold the setup button until the light flashes green and amber.",
            null,
            installCode = false,
        ),
        DeviceKind(
            "hrelay", "Heating relay (H-Relay)", R.drawable.ic_flame,
            "Check the relay is wired and powered.",
            "Press the SET button once. The light flashes amber. If it doesn't, reset the relay and try again.",
            "Put the cover back on the relay.",
            installCode = true,
        ),
        DeviceKind(
            "boiler", "Boiler relay", R.drawable.ic_flame,
            "Check the boiler relay is wired and powered.",
            "Hold the setup button for 2 seconds until the light flashes green and amber.",
            null,
            installCode = true,
        ),
        DeviceKind(
            "temphum", "Temperature and humidity sensor", R.drawable.moment_icon_72,
            "Take off the mounting plate and pull out the tape that keeps the battery from connecting.",
            "Press the setup button three times quickly until the light flashes amber. On the newer round sensor, hold the setup button for 3 seconds instead.",
            "Mount the sensor on the wall.",
            installCode = true,
        ),
    ),
    "Lights and shutters" to listOf(
        DeviceKind(
            "light", "Light switch or dimmer", R.drawable.moment_icon_29,
            "Check the switch is wired and powered.",
            "Press the switch three times quickly (the centre, or the top of a 2-gang switch) until its light flashes amber.",
            null,
            installCode = true,
        ),
        DeviceKind(
            "micromodule", "Micromodule", R.drawable.moment_icon_29,
            "Install the micromodule following its user guide, then switch the power on. Its light should be amber.",
            "Press its setup button three times quickly, using a small screwdriver. The light flashes amber and then turns green.",
            "Finish fitting the micromodule.",
            installCode = true,
        ),
        DeviceKind(
            "shutter", "Shutter switch", R.drawable.moment_icon_32,
            "Check the switch is wired and powered.",
            "Press the switch three times quickly until its light flashes amber.",
            null,
            installCode = true,
        ),
        DeviceKind(
            "fan", "Fan controller", R.drawable.moment_icon_53,
            "Check the controller is wired and powered.",
            "Hold the button for 8 seconds until the light flashes amber.",
            null,
            installCode = true,
        ),
    ),
    "Sensors and alarms" to listOf(
        DeviceKind(
            "motion", "Motion sensor", R.drawable.moment_icon_70,
            "Take off the mounting plate and pull out the battery tape.",
            "Press the setup button three times quickly until the light flashes amber.",
            "Mount the sensor on the wall or ceiling.",
            installCode = true,
        ),
        DeviceKind(
            "windowdoor", "Window or door sensor", R.drawable.moment_icon_68,
            "Take off the mounting plate and pull out the battery tape.",
            "Press the setup button three times quickly until the light flashes amber.",
            "Fit the sensor on the window or door.",
            installCode = true,
        ),
        DeviceKind(
            "leak", "Water leak sensor", R.drawable.moment_icon_75,
            "Make sure the batteries are in.",
            "Press the setup button three times quickly until the light flashes amber.",
            "Put the sensor where a leak would reach it.",
            installCode = true,
        ),
        DeviceKind(
            "smoke", "Smoke alarm", R.drawable.moment_icon_71,
            "Turn the alarm's power switch on with a screwdriver.",
            "Press the setup button three times within 2 seconds. The status light flashes amber.",
            null,
            installCode = true,
        ),
    ),
    "Plugs and sockets" to listOf(
        DeviceKind(
            "plug", "Smart plug", R.drawable.ic_plug,
            "Plug it into a socket and wait for its light to flash blue.",
            "Hold the on/off button for 2 seconds until the light flashes blue.",
            null,
            installCode = false,
        ),
        DeviceKind(
            "socket", "Wall socket", R.drawable.ic_plug,
            "Check the socket is wired and powered.",
            "Press the socket's setup button three times quickly until its light flashes amber.",
            null,
            installCode = true,
        ),
        DeviceKind(
            "twinsocket", "Twin socket", R.drawable.ic_plug,
            "Check the socket is wired and powered.",
            "Press the light button three times quickly until both lights flash.",
            "Turn both switches to Smart so the app can control them.",
            installCode = true,
        ),
    ),
    "Other" to listOf(
        DeviceKind(
            "other", "Another device", R.drawable.ic_tune,
            null,
            "Put the device into pairing mode as its instructions describe.",
            null,
            installCode = true,
        ),
    ),
)

/** Choose what to add. */
@Composable
fun AddDeviceScreen(vm: HubViewModel, snackbar: SnackbarHostState) {
    val nav = LocalNav.current
    DetailScaffold("Add a device", snackbar, onBack = { nav.pop() }, loading = vm.loading) { padding ->
        SettingsColumn(padding) {
            Text("Choose the device you're adding for steps on how to join it.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            DEVICE_KINDS.forEach { (group, kinds) ->
                Section(group) {
                    kinds.forEachIndexed { i, kind ->
                        if (i > 0) RowDivider()
                        InfoRow(kind.title, icon = painterResource(kind.icon), showChevron = true) { nav.push(Screen.DeviceSetup(kind.id)) }
                    }
                }
            }
        }
    }
}

private enum class Stage { BEFORE, CODE, READY, SEARCHING, JOINED, TIMED_OUT }

/** Steps for one kind of device: get it ready, open the hub, wait for it, then finish. */
@Composable
fun DeviceSetupScreen(vm: HubViewModel, snackbar: SnackbarHostState, kindId: String) {
    val nav = LocalNav.current
    val dialogs = LocalDialogs.current
    val context = LocalContext.current
    val kind = DEVICE_KINDS.flatMap { it.second }.firstOrNull { it.id == kindId } ?: return
    var stage by rememberSaveable { mutableStateOf(if (kind.before != null) Stage.BEFORE else if (kind.installCode) Stage.CODE else Stage.READY) }
    var code by remember { mutableStateOf<InstallCode?>(null) }
    var known by rememberSaveable { mutableStateOf<List<Int>>(emptyList()) }
    var joinedId by rememberSaveable { mutableIntStateOf(0) }
    var left by rememberSaveable { mutableIntStateOf(PAIR_SECONDS) }
    val devices by rememberUpdatedState(vm.state?.devices.orEmpty())

    fun start() {
        known = devices.map { it.id }
        left = PAIR_SECONDS
        stage = Stage.SEARCHING
        val c = code
        vm.run { if (c != null) it.pairWithInstallCode(c.address, c.code, PAIR_SECONDS) else it.permitJoin(PAIR_SECONDS) }
    }

    fun cancel() {
        if (stage == Stage.SEARCHING) vm.run { it.stopPairing() }
        nav.pop()
    }

    // While waiting, reload every few seconds and look for a device that wasn't there before.
    if (stage == Stage.SEARCHING) {
        LaunchedEffect(Unit) {
            while (left > 0) {
                delay(1000)
                left--
                if (left % 4 == 0) vm.refresh()
                val new = devices.firstOrNull { it.id !in known }
                if (new != null) {
                    joinedId = new.id
                    stage = Stage.JOINED
                    return@LaunchedEffect
                }
            }
            stage = Stage.TIMED_OUT
        }
    }
    // Leaving mid-search closes the hub to new devices again.
    val searching by rememberUpdatedState(stage == Stage.SEARCHING)
    DisposableEffect(Unit) { onDispose { if (searching) vm.run { it.stopPairing() } } }

    DetailScaffold("Add ${kind.title.lowercase()}", snackbar, onBack = ::cancel, loading = false) { padding ->
        SettingsColumn(padding) {
            when (stage) {
                Stage.BEFORE -> {
                    StepCard("Before you start", kind.before.orEmpty())
                    Buttons(next = "Next") { stage = if (kind.installCode) Stage.CODE else Stage.READY }
                }
                Stage.CODE -> {
                    StepCard(
                        "QR code",
                        "Look for a QR code on the device, usually on the top or under the battery cover, next to the install code. " +
                            "Scanning it lets the hub accept only this device.",
                    )
                    Button(onClick = {
                        scanInstallCode(context, dialogs, onError = { vm.message = it }) { code = it; stage = Stage.READY }
                    }, modifier = Modifier.fillMaxWidth()) { Text("Scan the QR code") }
                    OutlinedButton(onClick = {
                        typeInstallCode(dialogs) { code = it; stage = Stage.READY }
                    }, modifier = Modifier.fillMaxWidth()) { Text("Type the code by hand") }
                    OutlinedButton(onClick = {
                        dialogs.confirm(
                            "Without the code the hub accepts any device that asks to join in the next two minutes, so add only one device at a time.",
                            "Continue",
                        ) { code = null; stage = Stage.READY }
                    }, modifier = Modifier.fillMaxWidth()) { Text("Join without a code") }
                }
                Stage.READY -> {
                    code?.let { StepCard("Device", "Address ${it.address}") }
                    StepCard(
                        "Join",
                        "Tap Start, then straight away:\n\n${kind.join}\n\nThe hub waits up to two minutes for it.",
                    )
                    Buttons(next = "Start", onNext = ::start)
                }
                Stage.SEARCHING -> {
                    StepCard("Looking for the device…", "${kind.join}\n\n${left / 60}:${"%02d".format(left % 60)} left")
                    LinearProgressIndicator(progress = { 1f - left / PAIR_SECONDS.toFloat() }, modifier = Modifier.fillMaxWidth())
                    OutlinedButton(onClick = ::cancel, modifier = Modifier.fillMaxWidth()) { Text("Stop") }
                }
                Stage.JOINED -> {
                    val device = vm.state?.devices?.firstOrNull { it.id == joinedId }
                    StepCard("Joined", "${device?.let { deviceName(it, withRoom = false) } ?: kind.title} has joined the hub.")
                    kind.after?.let { StepCard("Next", it) }
                    // A plug starts with the hub's plug icon; offer to change it, as the official setup does.
                    val plug = plugForDevice(vm.state, joinedId)
                    val equipment = plug?.let { equipmentEntry(vm.state, it.equipmentId) }
                    if (plug != null && equipment != null) {
                        val icon = EQUIPMENT_ICONS[equipmentIconId(equipment)]
                        Section("What is plugged in?") {
                            InfoRow(
                                "Icon",
                                icon?.name ?: "Plug",
                                icon = painterResource(icon?.drawable ?: R.drawable.ic_plug),
                                showChevron = true,
                            ) { choosePlugIcon(dialogs, vm, plug.equipmentId, equipment) }
                        }
                    }
                    StepCard("Room and name", "Open its settings to choose its room and give it a name.")
                    Button(onClick = {
                        nav.pop()
                        if (device != null) nav.push(Screen.DeviceDetails(device.id))
                    }, modifier = Modifier.fillMaxWidth()) { Text("Device settings") }
                    OutlinedButton(onClick = { nav.pop() }, modifier = Modifier.fillMaxWidth()) { Text("Done") }
                }
                Stage.TIMED_OUT -> {
                    StepCard(
                        "No device found",
                        "Nothing joined in two minutes. Check the device is powered and close enough to the hub, reset it if its light isn't flashing, and try again.",
                    )
                    Buttons(next = "Try again", onNext = ::start)
                }
            }
        }
    }
}

@Composable
private fun StepCard(title: String, text: String) {
    Section(title) {
        Text(text, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(16.dp))
    }
}

@Composable
private fun Buttons(next: String, onNext: () -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
        Button(onClick = onNext) { Text(next) }
    }
    Spacer(Modifier.height(8.dp))
}

/** Scans a device's QR code for its address and install code. */
fun scanInstallCode(context: Context, dialogs: DialogHost, onError: (String) -> Unit, onFound: (InstallCode) -> Unit) {
    val options = com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions.Builder()
        .setBarcodeFormats(
            com.google.mlkit.vision.barcode.common.Barcode.FORMAT_QR_CODE,
            com.google.mlkit.vision.barcode.common.Barcode.FORMAT_DATA_MATRIX,
        )
        .build()
    com.google.mlkit.vision.codescanner.GmsBarcodeScanning.getClient(context, options).startScan()
        .addOnSuccessListener { barcode ->
            val found = barcode.rawValue?.let(InstallCodeQr::parse)
            if (found != null) onFound(found)
            else dialogs.message("Install code", "That code doesn't hold a device address and install code. Try another code on the device or its box, or type it by hand.")
        }
        .addOnFailureListener { e -> onError("The QR scanner isn't available: ${e.message ?: "unknown error"}") }
}

/** Asks for a device's address and install code as printed on it. */
fun typeInstallCode(dialogs: DialogHost, onFound: (InstallCode) -> Unit) {
    dialogs.prompt("Device address (16 characters)", "") { address ->
        dialogs.prompt("Install code (36 characters)", "") { code ->
            if (!InstallCodeQr.isValid(address, code)) {
                dialogs.message(
                    "Install code",
                    "The address should be 16 and the install code 36 letters and numbers (0–9, A–F), as printed on the device.",
                )
            } else {
                onFound(InstallCode(InstallCodeQr.clean(address), InstallCodeQr.clean(code)))
            }
        }
    }
}
