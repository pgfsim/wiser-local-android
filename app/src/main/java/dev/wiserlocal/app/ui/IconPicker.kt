package dev.wiserlocal.app.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

/** The drawable for a hub IconId, or [fallback] for one this app has no icon for. */
@DrawableRes
fun momentIcon(iconId: Int, @DrawableRes fallback: Int): Int = MOMENT_ICONS[iconId]?.drawable ?: fallback

/** The icon at the start of the Moment and automation editors; tap it to choose another. */
@Composable
fun IconChooser(iconId: Int, @DrawableRes fallback: Int, enabled: Boolean, onPick: (Int) -> Unit) {
    val dialogs = LocalDialogs.current
    val name = MOMENT_ICONS[iconId]?.name ?: "No icon"
    Box(
        Modifier
            .size(56.dp)
            .background(MaterialTheme.colorScheme.primaryContainer, RoundedCornerShape(16.dp))
            .clickable(enabled = enabled, role = Role.Button, onClickLabel = "Choose an icon") {
                dialogs.icons(iconId, onPick = onPick)
            }
            .semantics { contentDescription = "Icon: $name" },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painterResource(momentIcon(iconId, fallback)),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onPrimaryContainer,
            modifier = Modifier.size(28.dp),
        )
    }
}

/**
 * A grid of every icon in [icons] (the Moment icons unless given); picking one closes the dialog.
 * With [groups] (heading, icon ids), the icons are shown under those headings instead.
 */
@OptIn(ExperimentalLayoutApi::class)
fun DialogHost.icons(
    selected: Int,
    icons: Map<Int, MomentIcon> = MOMENT_ICONS,
    groups: List<Pair<String, List<Int>>>? = null,
    onPick: (Int) -> Unit,
) = show {
    val scroll = rememberScrollState()
    var listTop by remember { mutableFloatStateOf(0f) }
    var selectedTop by remember { mutableIntStateOf(-1) }
    // Open with the current icon in view; most of the list is below the fold.
    LaunchedEffect(selectedTop) {
        if (selectedTop > 0) scroll.scrollTo((selectedTop - scroll.viewportSize / 3).coerceAtLeast(0))
    }
    val sections = groups?.map { (title, ids) -> title to ids.mapNotNull { id -> icons[id]?.let { id to it } } }
        ?: listOf("" to icons.toList())
    AlertDialog(
        onDismissRequest = ::close,
        title = { Text("Choose an icon") },
        text = {
            Column(
                Modifier
                    .fillMaxWidth()
                    .verticalScroll(scroll)
                    .onGloballyPositioned { listTop = it.positionInRoot().y + scroll.value },
            ) {
                sections.forEach { (title, items) ->
                    if (title.isNotEmpty()) {
                        Text(
                            title,
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(start = 4.dp, top = 12.dp, bottom = 4.dp),
                        )
                    }
                    FlowRow(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(4.dp, if (title.isEmpty()) Alignment.CenterHorizontally else Alignment.Start),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        items.forEach { (id, icon) ->
                            val chosen = id == selected
                            Box(
                                Modifier
                                    .size(48.dp)
                                    .then(
                                        if (chosen) {
                                            Modifier
                                                .background(MaterialTheme.colorScheme.primaryContainer, RoundedCornerShape(12.dp))
                                                .border(2.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(12.dp))
                                                .onGloballyPositioned { selectedTop = (it.positionInRoot().y + scroll.value - listTop).toInt() }
                                        } else Modifier
                                    )
                                    .clickable(role = Role.Button) { close(); onPick(id) }
                                    .semantics {
                                        contentDescription = icon.name
                                        this.selected = chosen
                                    },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    painterResource(icon.drawable),
                                    contentDescription = null,
                                    tint = if (chosen) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = ::close) { Text("Cancel") } },
    )
}
