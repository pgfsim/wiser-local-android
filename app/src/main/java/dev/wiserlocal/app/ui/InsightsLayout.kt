package dev.wiserlocal.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** The Insights cards that can be hidden and reordered, by key, with the name shown for each. */
val INSIGHTS_CARDS = linkedMapOf(
    "savings" to "Energy saved",
    "weather" to "Heating and the weather",
    "activity" to "Activity and environment",
    "heat" to "Heat report",
)

/** The Insights cards to show, in order; every card in its usual order until the user picks. */
fun insightsCardKeys(vm: HubViewModel): List<String> =
    vm.insightsCards?.filter { it in INSIGHTS_CARDS } ?: INSIGHTS_CARDS.keys.toList()

/** Pick which cards show on Insights, and their order. */
@Composable
fun InsightsLayoutScreen(vm: HubViewModel, snackbar: SnackbarHostState) {
    val nav = LocalNav.current
    DetailScaffold("Insights cards", snackbar, onBack = { nav.pop() }) { padding ->
        SettingsColumn(padding) {
            val chosen = insightsCardKeys(vm)
            val ordered = chosen + INSIGHTS_CARDS.keys.filter { it !in chosen }
            Text(
                "Ticked cards show on Insights in this order.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
            Section("Cards") {
                ordered.forEachIndexed { index, key ->
                    if (index > 0) RowDivider()
                    val on = key in chosen
                    val toggle = { vm.saveInsightsCards(if (on) chosen - key else chosen + key) }
                    Row(
                        Modifier.fillMaxWidth().clickable(onClick = toggle).padding(start = 8.dp, end = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(checked = on, onCheckedChange = { toggle() })
                        Text(INSIGHTS_CARDS.getValue(key), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                        val position = chosen.indexOf(key)
                        IconButton(
                            onClick = { vm.saveInsightsCards(chosen.toMutableList().apply { add(position - 1, removeAt(position)) }) },
                            enabled = on && position > 0,
                        ) { Icon(Icons.Default.KeyboardArrowUp, contentDescription = "Move up") }
                        IconButton(
                            onClick = { vm.saveInsightsCards(chosen.toMutableList().apply { add(position + 1, removeAt(position)) }) },
                            enabled = on && position < chosen.size - 1,
                        ) { Icon(Icons.Default.KeyboardArrowDown, contentDescription = "Move down") }
                    }
                }
            }
        }
    }
}
