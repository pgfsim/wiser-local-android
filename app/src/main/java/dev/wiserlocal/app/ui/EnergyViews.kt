package dev.wiserlocal.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import dev.wiserlocal.app.EnergyRange
import dev.wiserlocal.app.LoadHistory
import kotlinx.coroutines.delay
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

/*
 * History and Live, the official app's Energy tab views beside Insights. Both read Wiser's
 * cloud Energy service (energy measured by smart plugs and other meters), not the hub.
 */

private val VIEWS = listOf("Insights", "History", "Live")

@Composable
fun EnergyViewSwitch(selected: Int, onSelect: (Int) -> Unit) {
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        VIEWS.forEachIndexed { i, label ->
            SegmentedButton(
                selected = selected == i,
                onClick = { onSelect(i) },
                shape = SegmentedButtonDefaults.itemShape(i, VIEWS.size),
                icon = {},
            ) { Text(label) }
        }
    }
}

/** kWh with enough decimals to show a small appliance's use. */
private fun kwh(value: Double): String = if (value < 10) "%.2f kWh".format(value) else "%.1f kWh".format(value)

private fun kw(value: Double): String = if (value < 1) "${Math.round(value * 1000)} W" else "%.2f kW".format(value)

/** One bar of the chart: its label, its kWh per load, and the text shown when it is picked. */
private data class Slot(val label: String, val title: String, val kwh: List<Double>, val bold: Boolean = false) {
    val total get() = kwh.sum()
}

/** Bars for every hour, day or month of the period up to now, filled from [h]'s data. */
private fun slots(h: LoadHistory, now: LocalDateTime = LocalDateTime.now()): List<Slot> {
    val n = h.loads.size
    fun data(match: (LocalDateTime) -> Boolean) = h.periods.firstOrNull { match(it.start) }?.kwh?.let { k -> List(n) { k.getOrElse(it) { 0.0 } } } ?: List(n) { 0.0 }
    val start = h.range.periodStart(h.date)
    return when (h.range) {
        EnergyRange.DAY -> {
            val last = if (start == now.toLocalDate()) now.hour else 23
            (0..last).map { hour ->
                Slot("%02d".format(hour), "From %02d:00 to %02d:00".format(hour, (hour + 1) % 24), data { it.toLocalDate() == start && it.hour == hour })
            }
        }
        EnergyRange.MONTH -> {
            val month = YearMonth.from(start)
            val last = if (month == YearMonth.from(now)) now.dayOfMonth else month.lengthOfMonth()
            (1..last).map { day ->
                val date = month.atDay(day)
                Slot(if (day == 1 || day % 5 == 0) "$day" else "", date.format(DateTimeFormatter.ofPattern("EEEE d MMMM")), data { it.toLocalDate() == date })
            }
        }
        EnergyRange.YEAR -> {
            val year = start!!.year
            val last = if (year == now.year) now.monthValue else 12
            (1..last).map { m ->
                val month = YearMonth.of(year, m)
                Slot(month.month.getDisplayName(TextStyle.NARROW, Locale.UK), month.format(DateTimeFormatter.ofPattern("MMMM yyyy")), data { YearMonth.from(it) == month })
            }
        }
        EnergyRange.ALL -> h.periods.map { p ->
            Slot("'%02d".format(p.start.year % 100), "${p.start.year}", List(n) { p.kwh.getOrElse(it) { 0.0 } })
        }
    }
}

/** "From 00:00 today", "December 2026" and so on. */
private fun periodText(range: EnergyRange, date: LocalDate): String {
    val today = LocalDate.now()
    return when (range) {
        EnergyRange.DAY -> when (date) {
            today -> "From 00:00 today"
            today.minusDays(1) -> "Yesterday"
            else -> date.format(DateTimeFormatter.ofPattern("EEEE d MMMM yyyy"))
        }
        EnergyRange.MONTH -> date.format(DateTimeFormatter.ofPattern("MMMM yyyy"))
        EnergyRange.YEAR -> "${date.year}"
        EnergyRange.ALL -> "All time"
    }
}

private fun totalTitle(range: EnergyRange, date: LocalDate): String {
    val today = LocalDate.now()
    val current = range.periodStart(date) == range.periodStart(today)
    return when (range) {
        EnergyRange.DAY -> if (current) "So far today" else "Total for the day"
        EnergyRange.MONTH -> if (current) "So far this month" else "Total for the month"
        EnergyRange.YEAR -> if (current) "So far this year" else "Total for the year"
        EnergyRange.ALL -> "All time"
    }
}

fun LazyListScope.historyItems(vm: HubViewModel) {
    item { HistoryCard(vm) }
}

@Composable
private fun HistoryCard(vm: HubViewModel) {
    LaunchedEffect(Unit) { vm.showHistory() }
    val range = vm.historyRange
    val date = vm.historyDate
    val today = LocalDate.now()
    val history = vm.energyHistory?.takeIf { it.range == range && range.periodStart(it.date) == range.periodStart(date) }
    val colors = loadColors()
    var hidden by remember { mutableStateOf(setOf<String>()) }

    EnergyCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Consumption", style = MaterialTheme.typography.titleLarge)
                Text(range.label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Box {
                var open by remember { mutableStateOf(false) }
                OutlinedButton(onClick = { open = true }) {
                    Text(range.label)
                    Icon(Icons.Default.ArrowDropDown, contentDescription = null)
                }
                DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                    EnergyRange.entries.forEach { r ->
                        DropdownMenuItem(
                            text = { Text(r.label) },
                            trailingIcon = { if (r == range) Icon(Icons.Default.Check, contentDescription = "Selected") },
                            onClick = { open = false; if (r != range) vm.showHistory(r, today) },
                        )
                    }
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (range != EnergyRange.ALL) {
                IconButton(onClick = { vm.showHistory(range, range.step(date, -1)) }) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "Earlier")
                }
            }
            Text(periodText(range, date), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f).padding(horizontal = 8.dp))
            if (range != EnergyRange.ALL) {
                val next = range.step(date, 1)
                IconButton(onClick = { vm.showHistory(range, next) }, enabled = range.periodStart(next)!! <= today) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Later")
                }
            }
        }
        if (vm.historyBusy) LinearProgressIndicator(Modifier.fillMaxWidth())

        when {
            history == null && vm.historyError != null -> Note("Couldn't load energy history: ${vm.historyError}")
            history == null -> Note("Loading…")
            history.loads.isEmpty() -> Note("No energy was measured in this period.")
            else -> {
                val bars = remember(history) { slots(history) }
                var picked by remember(history) { mutableStateOf(bars.indexOfLast { it.total > 0 }.takeIf { it >= 0 } ?: bars.lastIndex) }
                val names = history.loads.map { it.name }
                // Tapping a device's tile hides or shows its part of the bars; figures stay as they are.
                val toggle: (String) -> Unit = { name -> hidden = if (name in hidden) hidden - name else hidden + name }
                val shown = bars.map { bar -> bar.kwh.mapIndexed { i, v -> if (names.getOrNull(i) in hidden) 0.0 else v } }
                BarChart(shown, bars.map { it.label }, picked, colors) { picked = it }
                bars.getOrNull(picked)?.let { slot ->
                    Text(slot.title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 8.dp))
                    LoadTiles(names, slot.kwh, colors, hidden, toggle)
                }
                Text(totalTitle(range, date), style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 8.dp))
                Text(
                    kwh(history.total),
                    style = MaterialTheme.typography.headlineMedium,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (names.size > 1) LoadTiles(names, history.loadTotals(), colors, hidden, toggle)
                if (history.estimated) Note("These are Wiser's estimates; nothing was measured in this period.")
            }
        }
    }
}

fun LazyListScope.liveItems(vm: HubViewModel) {
    item { LiveCard(vm) }
}

@Composable
private fun LiveCard(vm: HubViewModel) {
    // Every 5 seconds while the view is on screen and the app is in front, as the official app does.
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(Unit) {
        while (true) {
            if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) vm.loadLive()
            delay(5_000)
        }
    }
    val live = vm.liveEnergy
    val colors = loadColors()
    EnergyCard {
        Text("Right now  |  Updated every 5 seconds", style = MaterialTheme.typography.bodyLarge)
        when {
            live == null && vm.liveError != null -> {
                Text("Unable to retrieve data…", fontStyle = FontStyle.Italic, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(vm.liveError!!, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            live == null -> Note("Loading…")
            else -> {
                val total = live.totalKw ?: live.loads.sumOf { it.kw }
                Text(kw(total), style = MaterialTheme.typography.displaySmall, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
                Text(
                    "Being used now by measured devices",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (live.loads.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        live.loads.forEachIndexed { i, load -> LoadTile(load.name, kw(load.kw), colors[i % colors.size], Modifier.fillMaxWidth()) }
                    }
                }
                live.todayKwh?.let {
                    Text("So far today", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 8.dp))
                    Text(kwh(it), style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
                }
                if (live.hourly.isNotEmpty()) {
                    val hours = live.hourly.map { (t, _) -> "%02d".format(t.hour) }
                    var picked by remember(live.hourly.size) { mutableStateOf(live.hourly.lastIndex) }
                    BarChart(live.hourly.map { listOf(it.second) }, hours, picked, listOf(colors[0])) { picked = it }
                    live.hourly.getOrNull(picked)?.let { (t, v) ->
                        Text("From %02d:00 to %02d:00 · %s".format(t.hour, (t.hour + 1) % 24, kwh(v)), style = MaterialTheme.typography.bodyMedium)
                    }
                }
                vm.liveError?.let { Text("Last update failed: $it", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
            }
        }
    }
}

@Composable
private fun EnergyCard(content: @Composable () -> Unit) {
    Card(shape = CardShape, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { content() }
    }
}

@Composable
private fun Note(text: String) {
    Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun loadColors(): List<Color> = listOf(
    MaterialTheme.colorScheme.primary,
    MaterialTheme.colorScheme.tertiary,
    MaterialTheme.colorScheme.secondary,
    MaterialTheme.colorScheme.error,
    MaterialTheme.colorScheme.inversePrimary,
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LoadTiles(
    names: List<String>,
    values: List<Double>,
    colors: List<Color>,
    hidden: Set<String> = emptySet(),
    onToggle: ((String) -> Unit)? = null,
) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        names.forEachIndexed { i, name ->
            LoadTile(
                name,
                kwh(values.getOrElse(i) { 0.0 }),
                colors[i % colors.size],
                shown = name !in hidden,
                onToggle = onToggle?.let { { it(name) } },
            )
        }
    }
}

/**
 * A device and its figure, with its chart colour down the side. With [onToggle] the tile
 * switches the device on and off in the chart; a hidden device's tile is outlined and dimmed.
 */
@Composable
private fun LoadTile(
    name: String,
    value: String,
    color: Color,
    modifier: Modifier = Modifier,
    shown: Boolean = true,
    onToggle: (() -> Unit)? = null,
) {
    val shape = RoundedCornerShape(12.dp)
    val toggle = if (onToggle != null) Modifier.clip(shape).toggleable(value = shown, role = Role.Checkbox) { onToggle() } else Modifier
    Row(
        modifier
            .then(toggle)
            .then(
                if (shown) Modifier.background(MaterialTheme.colorScheme.surfaceContainerHighest, shape)
                else Modifier.border(1.dp, MaterialTheme.colorScheme.outlineVariant, shape),
            )
            .padding(horizontal = 12.dp, vertical = 10.dp)
            .alpha(if (shown) 1f else 0.5f),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(4.dp).height(32.dp).background(color, RoundedCornerShape(2.dp)))
        Column(Modifier.padding(start = 12.dp)) {
            Text(name, style = MaterialTheme.typography.bodyMedium)
            Text(value, style = MaterialTheme.typography.titleMedium)
        }
    }
}

/**
 * Stacked bars, one per entry of [values] (each a list of parts in [colors] order). Tapping a
 * bar picks it; the picked bar is drawn solid and its label bold.
 */
@Composable
private fun BarChart(values: List<List<Double>>, labels: List<String>, picked: Int, colors: List<Color>, onPick: (Int) -> Unit) {
    val max = values.maxOfOrNull { it.sum() }?.takeIf { it > 0 } ?: 1.0
    val axis = MaterialTheme.colorScheme.outlineVariant
    val count = values.size.coerceAtLeast(1)
    Column {
        Canvas(
            Modifier
                .fillMaxWidth()
                .height(160.dp)
                .pointerInput(count) { detectTapGestures { onPick((it.x / size.width * count).toInt().coerceIn(0, count - 1)) } },
        ) {
            val slot = size.width / count
            val barWidth = (slot * 0.6f).coerceAtLeast(2f)
            values.forEachIndexed { i, parts ->
                var top = size.height
                parts.forEachIndexed { p, v ->
                    if (v <= 0) return@forEachIndexed
                    val h = (v / max * (size.height - 4)).toFloat()
                    top -= h
                    val alpha = if (i == picked) 1f else 0.45f
                    drawRoundRect(
                        colors[p % colors.size].copy(alpha = alpha),
                        topLeft = Offset(i * slot + (slot - barWidth) / 2, top),
                        size = Size(barWidth, h),
                        cornerRadius = CornerRadius(3f, 3f),
                    )
                }
            }
            drawLine(axis, Offset(0f, size.height), Offset(size.width, size.height), strokeWidth = 2f)
            val x = picked * slot + slot / 2
            drawLine(axis, Offset(x, 0f), Offset(x, size.height), strokeWidth = 1f)
        }
        Row(Modifier.fillMaxWidth()) {
            labels.forEachIndexed { i, label ->
                Text(
                    label,
                    fontSize = 10.sp,
                    fontWeight = if (i == picked) FontWeight.Bold else FontWeight.Normal,
                    color = if (i == picked) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}
