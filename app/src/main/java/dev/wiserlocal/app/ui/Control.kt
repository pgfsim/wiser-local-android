package dev.wiserlocal.app.ui

import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import dev.wiserlocal.app.Ctl
import dev.wiserlocal.app.Equipment
import dev.wiserlocal.app.HubState
import dev.wiserlocal.app.R
import dev.wiserlocal.app.SimpleDevice
import org.json.JSONObject

/**
 * Every room, the hot water and the other devices (plugs, lights, shutters, sensors, chargers…),
 * one tab per room plus "Unassigned" for devices in no room, as in the official app.
 */
@Composable
fun ControlTab(vm: HubViewModel, modifier: Modifier) {
    val context = LocalContext.current
    val rooms = vm.state?.rooms.orEmpty()
    val devices = vm.state?.let { controlDevices(it) }.orEmpty()
    val roomIds = rooms.map { it.id }.toSet()
    val energy = devices.filter { it.roomId == ENERGY_CENTRE }
    val unassigned = devices.filter { it.roomId != ENERGY_CENTRE && (it.roomId == null || it.roomId !in roomIds) }
    // Extra tabs after the rooms, as in the official app.
    val extraTabs = listOfNotNull("Energy centre".takeIf { energy.isNotEmpty() }, "Unassigned".takeIf { unassigned.isNotEmpty() })
    val tabCount = rooms.size + extraTabs.size
    var selected by rememberSaveable { mutableIntStateOf(0) }
    if (selected > tabCount) selected = 0

    TabScaffold(
        "Control",
        vm,
        modifier,
        subtitle = updatedText(context, vm),
        belowBar = {
            if (tabCount > 0) {
                ScrollableTabRow(selectedTabIndex = selected, edgePadding = 8.dp) {
                    Tab(selected = selected == 0, onClick = { selected = 0 }, text = { Text("All") })
                    rooms.forEachIndexed { index, room ->
                        Tab(selected = selected == index + 1, onClick = { selected = index + 1 }, text = { Text(room.name) })
                    }
                    extraTabs.forEachIndexed { i, title ->
                        val index = rooms.size + 1 + i
                        Tab(selected = selected == index, onClick = { selected = index }, text = { Text(title) })
                    }
                }
            }
        },
    ) {
        val state = vm.state ?: return@TabScaffold
        if (selected == 0) {
            val heated = state.rooms.filter { it.hasHeating }
            if (heated.isNotEmpty()) item { SectionTitle("Heating") }
            heated.forEach { room -> item(key = "room${room.id}") { RoomCard(room, vm, full = true) } }
            state.hotWater?.let { hw ->
                item { SectionTitle("Hot water") }
                item(key = "hw") { HotWaterCard(hw, vm) }
            }
            // Other devices under the room they are in, then those in no room.
            state.rooms.forEach { room ->
                val inRoom = devices.filter { it.roomId == room.id }
                if (inRoom.isNotEmpty()) {
                    item(key = "devicesTitle${room.id}") { SectionTitle(room.name) }
                    deviceCards(inRoom, vm)
                }
            }
            if (energy.isNotEmpty()) {
                item(key = "devicesTitleEnergy") { SectionTitle("Energy centre") }
                deviceCards(energy, vm)
            }
            if (unassigned.isNotEmpty()) {
                item(key = "devicesTitleNone") { SectionTitle("Unassigned") }
                deviceCards(unassigned, vm)
            }
        } else if (selected > rooms.size) {
            deviceCards(if (extraTabs.getOrNull(selected - rooms.size - 1) == "Energy centre") energy else unassigned, vm)
        } else {
            val room = state.rooms.getOrNull(selected - 1) ?: return@TabScaffold
            if (room.hasHeating) item(key = "room${room.id}") { RoomCard(room, vm, full = true) }
            deviceCards(devices.filter { it.roomId == room.id }, vm)
            val heatingDevices = state.devices.filter { it.roomName == room.name }
            if (heatingDevices.isNotEmpty()) {
                item {
                    Section("Devices in ${room.name}") {
                        heatingDevices.forEachIndexed { index, device ->
                            if (index > 0) RowDivider()
                            InfoRow(
                                deviceName(device, withRoom = false),
                                deviceDetails(device).joinToString("\n"),
                                icon = painterResource(deviceIcon(device.type)),
                            )
                        }
                    }
                }
            }
        }
    }
}

/** A device for the Control tab: a smart plug (with its switch) or another piece of equipment. */
private sealed interface ControlDevice {
    val key: String
    val roomId: Int?

    class Plug(val plug: SimpleDevice) : ControlDevice {
        override val key = "plug${plug.id}"
        override val roomId = plug.roomId
    }

    class Item(val domain: String, val id: Int, val name: String, val data: JSONObject, override val roomId: Int?) : ControlDevice {
        override val key = "$domain$id"
    }
}

/**
 * The equipment the official app lists on its Control page, with the icon used here. Heating
 * devices, appliances measured by plugs (Equipment) and thermostat displays are left out, as there.
 */
private val CONTROL_DOMAINS = linkedMapOf(
    "Light" to R.drawable.moment_icon_29,
    "Shutter" to R.drawable.moment_icon_32,
    "FanController" to R.drawable.moment_icon_53,
    "EVSE" to R.drawable.moment_icon_40,
    "PTC" to R.drawable.moment_icon_52,
    "PTE" to R.drawable.moment_icon_52,
    "HeatPump" to R.drawable.moment_icon_24,
    "SmokeAlarmDevice" to R.drawable.moment_icon_71,
    "BinarySensor" to R.drawable.moment_icon_70,
    "ThresholdSensor" to R.drawable.moment_icon_72,
)

/** Room id for the official app's "Energy centre" group: PowerTags and heat pumps. */
private const val ENERGY_CENTRE = -1

private fun controlDevices(state: HubState): List<ControlDevice> {
    val roomIds = state.rooms.map { it.id }.toSet()
    val deviceRooms = state.devices.associate { it.id to it.roomId }
    val out = mutableListOf<ControlDevice>()
    state.plugs.forEach { out += ControlDevice.Plug(it) }
    CONTROL_DOMAINS.keys.forEach { domain ->
        val spec = Equipment.SPECS.firstOrNull { it.domain == domain } ?: return@forEach
        Equipment.items(state.domain, spec).forEach { (id, name, data) ->
            // Its own RoomId, else the room of the device it belongs to; energy meters and heat
            // pumps (and PowerTag C outputs in no room) go in the energy centre.
            val roomId = when {
                domain == "PTE" || domain == "HeatPump" -> ENERGY_CENTRE
                else -> data.optInt("RoomId", 0).takeIf { it in roomIds }
                    ?: data.optInt("DeviceId", 0).takeIf { it > 0 }?.let { deviceRooms[it] }
                    ?: (if (domain == "SmokeAlarmDevice") deviceRooms[id] else null)
                    ?: (if (domain == "PTC") ENERGY_CENTRE else null)
            }
            out += ControlDevice.Item(domain, id, name, data, roomId)
        }
    }
    return out
}

private fun LazyListScope.deviceCards(devices: List<ControlDevice>, vm: HubViewModel) {
    devices.forEach { device ->
        item(key = device.key) {
            when (device) {
                is ControlDevice.Plug -> PlugCard(device.plug, vm)
                is ControlDevice.Item -> EquipmentCard(device)
            }
        }
    }
}

/** Name and current readings; tap for the item's full page. */
@Composable
private fun EquipmentCard(item: ControlDevice.Item) {
    val nav = LocalNav.current
    val spec = Equipment.SPECS.first { it.domain == item.domain }
    val summary = spec.controls.filterIsInstance<Ctl.Info>().take(2)
        .mapNotNull { c -> Equipment.field(item.data, c.field)?.let { "${c.label}: ${c.format(it)}" } }
        .joinToString(" · ").ifEmpty { null }
    ListCard(
        icon = painterResource(CONTROL_DOMAINS[item.domain] ?: R.drawable.ic_tune),
        title = item.name,
        detail = summary,
        onClick = { nav.push(Screen.EquipmentItem(item.domain, item.id)) },
    )
}
