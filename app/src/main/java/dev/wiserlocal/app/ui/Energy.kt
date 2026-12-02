package dev.wiserlocal.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import dev.wiserlocal.app.HubState
import dev.wiserlocal.app.ElectricityTariff
import dev.wiserlocal.app.TariffRate
import dev.wiserlocal.app.TariffTimeSlot
import java.util.Currency
import java.util.Locale

/*
 * Energy management, as in the official app's Settings. Only the tariff is offered here:
 * power control needs a grid meter and AI schedules are a cloud service. The tariff lives
 * in Wiser's cloud, so these screens need the Wiser account sign-in.
 */

/** Whether the hub has a device that measures energy, which is when the official app offers a tariff. */
fun hasEnergyMonitoring(state: HubState?): Boolean {
    if (state == null) return false
    if (state.plugs.any { it.equipmentId > 0 }) return true
    val equipment = state.domain?.optJSONArray("Equipment") ?: return false
    return (0 until equipment.length()).any { equipment.optJSONObject(it) != null }
}

@Composable
fun EnergyManagementScreen(vm: HubViewModel, snackbar: SnackbarHostState) {
    val nav = LocalNav.current
    DetailScaffold("Energy management", snackbar, onBack = { nav.pop() }, loading = vm.loading) { padding ->
        SettingsColumn(padding) {
            Section {
                InfoRow("Tariff", "What you pay for electricity, and your supply limit", showChevron = true) { nav.push(Screen.Tariff) }
            }
            Text(
                "The tariff is kept in your Wiser account, not on the hub, so it needs you to be signed in to Wiser. " +
                    "The official app uses it to work out energy costs.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
        }
    }
}

@Composable
fun TariffScreen(vm: HubViewModel, snackbar: SnackbarHostState) {
    val nav = LocalNav.current
    LaunchedEffect(vm.cloudSignedIn) { vm.loadTariff() }
    DetailScaffold("Tariff", snackbar, onBack = { nav.pop() }, loading = vm.tariffBusy) { padding ->
        SettingsColumn(padding) {
            if (!vm.cloudSignedIn) {
                SignInNeeded(nav)
                return@SettingsColumn
            }
            val tariff = vm.electricityTariff
            Section {
                InfoRow(
                    "Electricity",
                    when {
                        tariff != null -> tariffSummary(tariff)
                        vm.tariffError != null -> "Couldn't load: ${vm.tariffError}"
                        else -> "Loading…"
                    },
                    showChevron = tariff != null,
                ) { if (tariff != null) nav.push(Screen.ElectricityTariff) else vm.loadTariff() }
            }
        }
    }
}

@Composable
private fun SignInNeeded(nav: Navigator) {
    Section {
        InfoRow("Sign in to Wiser", "The tariff is kept in your Wiser account. Sign in on the Insights tab, then come back.", showChevron = true) {
            nav.stack.clear()
            nav.tab = Tab.INSIGHTS
        }
    }
}

/** "Flat rate · £0.245 per kWh", "Time of use · 3 rates", "No contract". */
private fun tariffSummary(t: ElectricityTariff): String = when (t.contractType) {
    "FlatRate" -> "Flat rate" + (t.rates.firstOrNull()?.let { " · ${money(t.currency, it.rate)} per kWh" } ?: "")
    "TimeOfUse" -> "Time of use · ${t.rates.size} ${if (t.rates.size == 1) "rate" else "rates"}"
    "Dynamic" -> "Dynamic tariff"
    else -> "No contract"
}

private val CONTRACTS = listOf("None" to "No contract", "FlatRate" to "Flat rate", "TimeOfUse" to "Time of use")
private val PERIODS = listOf("Daily" to "Per day", "Weekly" to "Per week", "Monthly" to "Per month", "Yearly" to "Per year")

/** Contract limit ranges from the official app, per unit. */
private val LIMIT_RANGES = mapOf("kVA" to 1..42, "A" to 15..160, "W" to 1..42)

private fun unitLabel(type: String) = if (type == "W") "kW" else type

private fun limitText(t: ElectricityTariff): String? {
    if (t.limit <= 0) return null
    val value = if (t.limitType == "W") t.limit / 1000 else t.limit
    return "${trim(value)} ${unitLabel(t.limitType)}"
}

private fun trim(value: Double): String = java.math.BigDecimal(value).setScale(4, java.math.RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()

private fun symbol(currency: String): String = runCatching { Currency.getInstance(currency).getSymbol(Locale.UK) }.getOrDefault(currency)

private fun money(currency: String, amount: Double) = symbol(currency) + trim(amount)

private fun parseAmount(text: String): Double? = text.trim().replace(',', '.').toDoubleOrNull()

private fun hhmm(time: String): String = time.split(':').take(2).joinToString(":").ifEmpty { "00:00" }

private fun minutesOf(time: String): Int {
    val parts = time.split(':')
    return (parts.getOrNull(0)?.toIntOrNull() ?: 0) * 60 + (parts.getOrNull(1)?.toIntOrNull() ?: 0)
}

private fun timeOf(minutes: Int) = "%02d:%02d:00".format(minutes / 60, minutes % 60)

private fun slotDaysText(days: List<String>): String = when {
    days.size == 7 -> "Every day"
    days == ElectricityTariff.DAYS.take(5) -> "Weekdays"
    days == ElectricityTariff.DAYS.drop(5) -> "Weekends"
    else -> days.joinToString(", ") { it.take(3) }
}

/** Why the tariff can't be saved yet, as the official app checks it; null when it can. */
private fun problem(t: ElectricityTariff): String? {
    if (t.limit <= 0) return "Set your contract limit."
    when (t.contractType) {
        "FlatRate" -> if ((t.rates.singleOrNull()?.rate ?: 0.0) <= 0) return "Set the price per kWh."
        "TimeOfUse" -> {
            if (t.rates.any { it.rate <= 0 }) return "Every rate needs a price above 0."
            if (t.slots.isEmpty()) return "Add a time slot for a cheaper rate."
            t.rates.filter { it.type != "Peak" }.firstOrNull { r -> t.slots.none { it.rateId == r.id } }?.let {
                return "Give “${it.name}” at least one time slot."
            }
        }
    }
    return null
}

@Composable
fun ElectricityTariffScreen(vm: HubViewModel, snackbar: SnackbarHostState) {
    val nav = LocalNav.current
    val dialogs = LocalDialogs.current
    val saved = vm.electricityTariff
    var draft by remember { mutableStateOf(saved ?: ElectricityTariff.empty()) }
    val changed = saved == null || draft.json.toString() != saved.json.toString()
    val problem = problem(draft)

    fun leave() {
        if (changed) dialogs.confirm("Discard your changes to the tariff?", "Discard") { nav.pop() } else nav.pop()
    }
    BackHandler(onBack = ::leave)

    DetailScaffold(
        "Electricity",
        snackbar,
        onBack = ::leave,
        loading = vm.tariffBusy,
        actions = {
            TextButton(
                onClick = {
                    if (problem != null) dialogs.message("Not ready to save", problem)
                    else vm.saveTariff(draft) { nav.pop() }
                },
                enabled = changed && !vm.tariffBusy,
            ) { Text("Save") }
        },
    ) { padding ->
        SettingsColumn(padding) {
            val currency = draft.currency
            Section("My tariff") {
                val contracts = CONTRACTS + if (draft.contractType == "Dynamic") listOf("Dynamic" to "Dynamic tariff") else emptyList()
                InfoRow("Contract", contracts.firstOrNull { it.first == draft.contractType }?.second ?: draft.contractType, showChevron = true) {
                    dialogs.choice("Contract", contracts.map { it.second }, contracts.indexOfFirst { it.first == draft.contractType }) { i ->
                        draft = draft.withContract(contracts[i].first)
                    }
                }
                RowDivider()
                InfoRow("Contract limit", limitText(draft) ?: "Not set", showChevron = true) {
                    dialogs.contractLimit(draft) { type, limit -> draft = draft.edit { put("limitType", type); put("limit", limit) } }
                }
                if (draft.contractType != "None") {
                    RowDivider()
                    InfoRow(
                        "Standing charge",
                        "${PERIODS.firstOrNull { it.first == draft.subscriptionType }?.second ?: draft.subscriptionType} · ${money(currency, draft.subscription)}",
                        showChevron = true,
                    ) {
                        dialogs.standingCharge(draft) { type, amount ->
                            draft = draft.edit { put("subscriptionType", type); put("subscription", amount) }
                        }
                    }
                }
                if (draft.contractType == "FlatRate") {
                    val rate = draft.rates.firstOrNull()
                    RowDivider()
                    InfoRow("Price per kWh", rate?.takeIf { it.rate > 0 }?.let { money(currency, it.rate) } ?: "Not set", showChevron = true) {
                        dialogs.rate("Price per kWh", currency, null, rate?.rate ?: 0.0, null) { _, price ->
                            draft = draft.withRates(listOf((rate ?: TariffRate(0, "Flat rate", "Peak", 0.0)).copy(rate = price)))
                        }
                    }
                }
            }
            if (draft.contractType == "TimeOfUse") TimeOfUse(draft, dialogs) { draft = it }
            if (draft.contractType == "Dynamic") {
                Text(
                    "This tariff takes its prices from your energy supplier. Set it up in the official app.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
            }
            Text(
                when {
                    draft.contractType == "None" -> "With no contract, only your contract limit is kept."
                    problem != null && changed -> problem
                    else -> "Prices are in ${symbol(currency)} and include tax, as on your bill."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
        }
    }
}

/** Rates (a peak rate and up to five cheaper ones) and the time slots when the cheaper ones apply. */
@Composable
private fun TimeOfUse(draft: ElectricityTariff, dialogs: DialogHost, onChange: (ElectricityTariff) -> Unit) {
    val currency = draft.currency
    val rates = draft.rates
    val peak = rates.firstOrNull { it.type == "Peak" }
    val cheaper = rates.filter { it.type != "Peak" }
    Section("Rates") {
        InfoRow("Peak", peak?.takeIf { it.rate > 0 }?.let { "${money(currency, it.rate)} per kWh · any time not in a slot below" } ?: "Not set", showChevron = true) {
            dialogs.rate("Peak rate", currency, null, peak?.rate ?: 0.0, null) { _, price ->
                val p = (peak ?: TariffRate(0, "Peak", "Peak", 0.0)).copy(rate = price)
                onChange(draft.withRates(listOf(p) + cheaper))
            }
        }
        cheaper.forEach { r ->
            RowDivider()
            InfoRow(r.name, "${money(currency, r.rate)} per kWh", showChevron = true) {
                dialogs.choice(r.name, listOf("Edit", "Delete")) { pick ->
                    if (pick == 0) {
                        dialogs.rate("Edit rate", currency, r.name, r.rate, peak?.rate, rates.map { it.name } - r.name) { name, price ->
                            onChange(draft.withRates(rates.map { if (it.id == r.id) it.copy(name = name!!, rate = price) else it }))
                        }
                    } else {
                        dialogs.confirm("Delete the rate “${r.name}” and its time slots?", "Delete") {
                            onChange(draft.withRates(rates - r).withSlots(draft.slots.filter { it.rateId != r.id }))
                        }
                    }
                }
            }
        }
        RowDivider()
        val canAdd = (peak?.rate ?: 0.0) > 0 && cheaper.size < 5
        InfoRow(
            "Add a rate",
            when {
                (peak?.rate ?: 0.0) <= 0 -> "Set the peak rate first"
                cheaper.size >= 5 -> "Five cheaper rates at most"
                else -> "A cheaper rate, such as off-peak"
            },
            titleColor = if (canAdd) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            onClick = if (canAdd) ({
                dialogs.rate("Add a rate", currency, "", 0.0, peak?.rate, rates.map { it.name }) { name, price ->
                    val id = (rates.maxOfOrNull { it.id } ?: -1) + 1
                    onChange(draft.withRates(rates + TariffRate(id, name!!, "OffPeak", price)))
                }
            }) else null,
        )
    }
    Section("Time slots") {
        val slots = draft.slots
        slots.forEach { s ->
            val rateName = rates.firstOrNull { it.id == s.rateId }?.name ?: "Rate ${s.rateId}"
            InfoRow(s.name, "$rateName · ${slotDaysText(s.days)} · ${hhmm(s.start)}–${hhmm(s.end)}", showChevron = true) {
                dialogs.choice(s.name, listOf("Edit", "Delete")) { pick ->
                    if (pick == 0) {
                        dialogs.slot(s, cheaper, slots.map { it.name } - s.name) { edited ->
                            onChange(draft.withSlots(slots.map { if (it.id == s.id) edited else it }))
                        }
                    } else {
                        dialogs.confirm("Delete the time slot “${s.name}”?", "Delete") { onChange(draft.withSlots(slots - s)) }
                    }
                }
            }
            RowDivider()
        }
        InfoRow(
            "Add a time slot",
            if (cheaper.isEmpty()) "Add a cheaper rate first" else "When a cheaper rate applies",
            titleColor = if (cheaper.isNotEmpty()) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            onClick = if (cheaper.isNotEmpty()) ({
                val id = (slots.maxOfOrNull { it.id } ?: -1) + 1
                val blank = TariffTimeSlot(id, "", ElectricityTariff.DAYS, "00:00:00", "07:00:00", cheaper.first().id)
                dialogs.slot(blank, cheaper, slots.map { it.name }) { onChange(draft.withSlots(slots + it)) }
            }) else null,
        )
    }
}

/** Unit (kVA, A, or kW where already in use) and value, in the official app's ranges. */
private fun DialogHost.contractLimit(t: ElectricityTariff, onOk: (type: String, limit: Double) -> Unit) = show {
    val units = listOf("kVA", "A") + if (t.limitType == "W") listOf("W") else emptyList()
    var type by remember { mutableStateOf(t.limitType.takeIf { it in units } ?: "kVA") }
    var text by remember { mutableStateOf(t.limit.takeIf { it > 0 }?.let { trim(if (t.limitType == "W") it / 1000 else it) } ?: "") }
    val range = LIMIT_RANGES.getValue(type)
    val value = text.trim().toIntOrNull()
    val error = if (text.isNotBlank() && (value == null || value !in range)) "Between ${range.first} and ${range.last} ${unitLabel(type)}" else null
    AlertDialog(
        onDismissRequest = ::close,
        title = { Text("Contract limit") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("The most power your supply allows, from your contract or meter.", style = MaterialTheme.typography.bodyMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    units.forEach { u ->
                        FilterChip(selected = type == u, onClick = { if (type != u) { type = u; text = "" } }, label = { Text(unitLabel(u)) })
                    }
                }
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    singleLine = true,
                    suffix = { Text(unitLabel(type)) },
                    isError = error != null,
                    supportingText = { Text(error ?: "${range.first} to ${range.last} ${unitLabel(type)}") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { close(); onOk(type, value!!.toDouble() * if (type == "W") 1000 else 1) },
                enabled = value != null && error == null,
            ) { Text("OK") }
        },
        dismissButton = { TextButton(onClick = ::close) { Text("Cancel") } },
    )
}

private fun DialogHost.standingCharge(t: ElectricityTariff, onOk: (type: String, amount: Double) -> Unit) = show {
    var type by remember { mutableStateOf(t.subscriptionType.takeIf { s -> PERIODS.any { it.first == s } } ?: "Daily") }
    var text by remember { mutableStateOf(trim(t.subscription)) }
    val amount = parseAmount(text)
    AlertDialog(
        onDismissRequest = ::close,
        title = { Text("Standing charge") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("The fixed charge on your bill, whatever you use.", style = MaterialTheme.typography.bodyMedium)
                PERIODS.chunked(2).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        row.forEach { (value, label) -> FilterChip(selected = type == value, onClick = { type = value }, label = { Text(label) }) }
                    }
                }
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    singleLine = true,
                    prefix = { Text(symbol(t.currency)) },
                    isError = text.isNotBlank() && (amount == null || amount < 0),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { close(); onOk(type, amount!!) }, enabled = amount != null && amount >= 0) { Text("OK") }
        },
        dismissButton = { TextButton(onClick = ::close) { Text("Cancel") } },
    )
}

/**
 * A price per kWh, with a [name] field when [name] isn't null. A cheaper rate must cost less
 * than [peak] and not reuse one of [taken] names, as the official app checks.
 */
private fun DialogHost.rate(
    title: String,
    currency: String,
    name: String?,
    initial: Double,
    peak: Double?,
    taken: List<String> = emptyList(),
    onOk: (name: String?, price: Double) -> Unit,
) = show {
    var nameText by remember { mutableStateOf(name ?: "") }
    var text by remember { mutableStateOf(if (initial > 0) trim(initial) else "") }
    val price = parseAmount(text)
    val error = when {
        text.isBlank() -> null
        price == null || price <= 0 -> "Enter a price above 0"
        peak != null && price >= peak -> "Must be less than the peak rate (${money(currency, peak)})"
        else -> null
    }
    val nameError = if (name != null && taken.any { it.equals(nameText.trim(), true) }) "A rate already has this name" else null
    val ok = price != null && error == null && nameError == null && (name == null || nameText.isNotBlank())
    AlertDialog(
        onDismissRequest = ::close,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (name != null) {
                    OutlinedTextField(
                        value = nameText,
                        onValueChange = { nameText = it },
                        singleLine = true,
                        label = { Text("Name") },
                        placeholder = { Text("Off-peak") },
                        isError = nameError != null,
                        supportingText = nameError?.let { { Text(it) } },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    singleLine = true,
                    label = { Text("Price per kWh") },
                    prefix = { Text(symbol(currency)) },
                    isError = error != null,
                    supportingText = error?.let { { Text(it) } },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { close(); onOk(name?.let { nameText.trim() }, price!!) }, enabled = ok) { Text("OK") }
        },
        dismissButton = { TextButton(onClick = ::close) { Text("Cancel") } },
    )
}

/** A time slot: name, which cheaper rate, days, and start and end times. */
private fun DialogHost.slot(initial: TariffTimeSlot, rates: List<TariffRate>, taken: List<String>, onOk: (TariffTimeSlot) -> Unit): Unit = show {
    var slot by remember { mutableStateOf(initial) }
    val nameError = if (taken.any { it.equals(slot.name.trim(), true) }) "A time slot already has this name" else null
    val dialogs = this@slot
    AlertDialog(
        onDismissRequest = ::close,
        title = { Text(if (initial.name.isEmpty()) "Add a time slot" else "Edit time slot") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = slot.name,
                    onValueChange = { slot = slot.copy(name = it) },
                    singleLine = true,
                    label = { Text("Name") },
                    placeholder = { Text("Night") },
                    isError = nameError != null,
                    supportingText = nameError?.let { { Text(it) } },
                    modifier = Modifier.fillMaxWidth(),
                )
                Text("Rate", style = MaterialTheme.typography.labelLarge)
                rates.chunked(2).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        row.forEach { r -> FilterChip(selected = slot.rateId == r.id, onClick = { slot = slot.copy(rateId = r.id) }, label = { Text(r.name) }) }
                    }
                }
                Text("Days", style = MaterialTheme.typography.labelLarge)
                ElectricityTariff.DAYS.chunked(4).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        row.forEach { d ->
                            FilterChip(
                                selected = d in slot.days,
                                onClick = { slot = slot.copy(days = ElectricityTariff.DAYS.filter { (it in slot.days) != (it == d) }) },
                                label = { Text(d.take(3)) },
                            )
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = {
                        val current = slot
                        dialogs.time("From", minutesOf(current.start)) { m -> dialogs.slotAgain(current.copy(start = timeOf(m)), rates, taken, onOk) }
                    }) { Text("From ${hhmm(slot.start)}") }
                    TextButton(onClick = {
                        val current = slot
                        dialogs.time("Until", minutesOf(current.end)) { m -> dialogs.slotAgain(current.copy(end = timeOf(m)), rates, taken, onOk) }
                    }) { Text("Until ${hhmm(slot.end)}") }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { close(); onOk(slot.copy(name = slot.name.trim())) },
                enabled = slot.name.isNotBlank() && nameError == null && slot.days.isNotEmpty() && slot.start != slot.end,
            ) { Text("OK") }
        },
        dismissButton = { TextButton(onClick = ::close) { Text("Cancel") } },
    )
}

/** Reopens the slot dialog after a time was picked (one dialog shows at a time). */
private fun DialogHost.slotAgain(slot: TariffTimeSlot, rates: List<TariffRate>, taken: List<String>, onOk: (TariffTimeSlot) -> Unit): Unit =
    slot(slot, rates, taken, onOk)
