package dev.wiserlocal.app.ui

import androidx.annotation.DrawableRes
import dev.wiserlocal.app.HubState
import dev.wiserlocal.app.R
import dev.wiserlocal.app.SimpleDevice
import org.json.JSONObject

/**
 * The icons a plug's appliance (its hub Equipment entry) can have, by the IconId the official
 * app stores and draws. The artwork is this app's own. Energy-centre icons (grid, solar,
 * battery: 1, 27–29) are left out, as plugs never measure those.
 */
val EQUIPMENT_ICONS: Map<Int, MomentIcon> = linkedMapOf(
    2 to MomentIcon(R.drawable.moment_icon_16, "Other"),
    3 to MomentIcon(R.drawable.moment_icon_0, "Dishwasher"),
    4 to MomentIcon(R.drawable.moment_icon_6, "Watering"),
    5 to MomentIcon(R.drawable.ic_plug, "Plug"),
    6 to MomentIcon(R.drawable.ic_fridge, "Fridge"),
    7 to MomentIcon(R.drawable.ic_eq_boiler, "Boiler"),
    8 to MomentIcon(R.drawable.moment_icon_59, "Water heater"),
    9 to MomentIcon(R.drawable.moment_icon_1, "Washing machine"),
    10 to MomentIcon(R.drawable.ic_eq_hob, "Hob"),
    11 to MomentIcon(R.drawable.moment_icon_2, "Tumble dryer"),
    12 to MomentIcon(R.drawable.ic_eq_freezer, "Freezer"),
    13 to MomentIcon(R.drawable.moment_icon_3, "Oven"),
    14 to MomentIcon(R.drawable.moment_icon_8, "Indoors"),
    15 to MomentIcon(R.drawable.moment_icon_25, "Light"),
    16 to MomentIcon(R.drawable.moment_icon_10, "Outdoors"),
    17 to MomentIcon(R.drawable.moment_icon_20, "Pool pump"),
    18 to MomentIcon(R.drawable.moment_icon_21, "Hot tub"),
    19 to MomentIcon(R.drawable.moment_icon_40, "Electric car"),
    20 to MomentIcon(R.drawable.moment_icon_24, "Heater"),
    21 to MomentIcon(R.drawable.ic_water, "Water"),
    22 to MomentIcon(R.drawable.ic_eq_aircon, "Air conditioning"),
    23 to MomentIcon(R.drawable.ic_fan, "Fan"),
    24 to MomentIcon(R.drawable.ic_eq_floorheat, "Floor heating"),
    25 to MomentIcon(R.drawable.moment_icon_22, "Heat pump"),
    26 to MomentIcon(R.drawable.ic_eq_microwave, "Microwave"),
    30 to MomentIcon(R.drawable.moment_icon_23, "Cold"),
    31 to MomentIcon(R.drawable.moment_icon_73, "Thermometer"),
    32 to MomentIcon(R.drawable.moment_icon_12, "Tablet"),
    33 to MomentIcon(R.drawable.moment_icon_11, "Home cinema"),
    34 to MomentIcon(R.drawable.moment_icon_35, "Camera"),
    35 to MomentIcon(R.drawable.moment_icon_14, "Music"),
    36 to MomentIcon(R.drawable.moment_icon_13, "Games"),
    37 to MomentIcon(R.drawable.ic_eq_phone, "Phone"),
    38 to MomentIcon(R.drawable.moment_icon_15, "Laptop"),
    39 to MomentIcon(R.drawable.ic_eq_tv, "TV"),
    40 to MomentIcon(R.drawable.ic_eq_computer, "Computer"),
    41 to MomentIcon(R.drawable.moment_icon_51, "Printer"),
    42 to MomentIcon(R.drawable.ic_eq_strip, "Power strip"),
    43 to MomentIcon(R.drawable.moment_icon_52, "Power"),
    44 to MomentIcon(R.drawable.moment_icon_74, "Humidifier"),
    45 to MomentIcon(R.drawable.ic_eq_aquarium, "Fish tank"),
    46 to MomentIcon(R.drawable.ic_eq_tree, "Christmas tree"),
    47 to MomentIcon(R.drawable.ic_eq_kettle, "Kettle"),
    48 to MomentIcon(R.drawable.moment_icon_27, "Bulb"),
    49 to MomentIcon(R.drawable.moment_icon_29, "Ceiling light"),
    50 to MomentIcon(R.drawable.moment_icon_30, "Lamp"),
    51 to MomentIcon(R.drawable.moment_icon_9, "Outdoor light"),
    52 to MomentIcon(R.drawable.moment_icon_53, "Cooling"),
    53 to MomentIcon(R.drawable.moment_icon_54, "Warming"),
    54 to MomentIcon(R.drawable.moment_icon_19, "Flame"),
)

/**
 * The icons offered for a plug or socket, under the three groups the official app's socket
 * icon picker uses, in its order. Each group is also the EquipmentFamily saved with its icons.
 */
val PLUG_ICON_GROUPS: List<Triple<String, String, List<Int>>> = listOf(
    Triple(
        "Plug", "ElectricalPlug",
        listOf(5, 32, 33, 34, 35, 36, 37, 38, 39, 40, 41, 42, 43, 44, 45, 46, 47, 26, 13, 3, 6, 12, 9, 11, 15, 48, 49, 50, 51, 30, 52, 22, 23, 19, 17, 18),
    ),
    Triple("Heating", "Heating", listOf(20, 53, 54)),
    Triple("Water heater", "WaterHeater", listOf(8)),
)

/** The family the official app saves with a picked plug icon: its group's. */
fun familyForIcon(iconId: Int): String = PLUG_ICON_GROUPS.firstOrNull { iconId in it.third }?.second ?: "ElectricalPlug"

/** The hub's EquipmentFamily icons, used when an entry has no IconId of its own (EquipmentExtensions). */
private val FAMILY_ICONS = mapOf(
    "ElectricalVehicle" to 19, "Heating" to 20, "AirConditioning" to 22, "ElectricalPlug" to 5,
    "Fridge" to 6, "Ventilation" to 23, "Lighting" to 15, "FloorHeating" to 24, "HeatPump" to 25,
    "WaterHeater" to 8, "WashingMachine" to 9, "Cooktop" to 10, "Dryer" to 11, "Freezer" to 12,
    "Oven" to 13, "PoolPump" to 17, "Jacuzzi" to 18, "Microwave" to 26, "Dishwasher" to 3,
    "IrrigationSystem" to 4, "Outdoor" to 16, "Indoor" to 14,
)

/** Opens the plug icon picker for an Equipment entry and saves the choice as the official app does. */
fun choosePlugIcon(dialogs: DialogHost, vm: HubViewModel, equipmentId: Int, equipment: JSONObject) {
    dialogs.icons(equipmentIconId(equipment), EQUIPMENT_ICONS, PLUG_ICON_GROUPS.map { it.first to it.third }) { picked ->
        vm.run("Icon changed") { it.setEquipmentType(equipmentId, familyForIcon(picked), picked) }
    }
}

/** The plug a hub device is, if it is one: matched on the SmartPlug entry's DeviceId, else its id. */
fun plugForDevice(state: HubState?, deviceId: Int): SimpleDevice? {
    state ?: return null
    val list = state.domain?.optJSONArray("SmartPlug")
    var plugId = deviceId
    if (list != null) for (i in 0 until list.length()) {
        val o = list.optJSONObject(i) ?: continue
        if (o.optInt("DeviceId", 0) == deviceId) { plugId = o.optInt("id"); break }
    }
    return state.plugs.firstOrNull { it.id == plugId }
}

/** The hub's Equipment entry with [id], if any. */
fun equipmentEntry(state: HubState?, id: Int): JSONObject? {
    if (id <= 0) return null
    val list = state?.domain?.optJSONArray("Equipment") ?: return null
    for (i in 0 until list.length()) list.optJSONObject(i)?.takeIf { it.optInt("id") == id }?.let { return it }
    return null
}

/** The IconId the official app draws for an Equipment entry: its own IconId, else its family's, else 2. */
fun equipmentIconId(equipment: JSONObject): Int =
    equipment.optInt("IconId", 0).takeIf { it > 0 } ?: FAMILY_ICONS[equipment.optString("EquipmentFamily")] ?: 2

/** The icon for a plug: the one set for the appliance it powers, else a plug. */
@DrawableRes
fun plugIcon(state: HubState?, plug: SimpleDevice): Int =
    equipmentEntry(state, plug.equipmentId)?.let { EQUIPMENT_ICONS[equipmentIconId(it)]?.drawable } ?: R.drawable.ic_plug
