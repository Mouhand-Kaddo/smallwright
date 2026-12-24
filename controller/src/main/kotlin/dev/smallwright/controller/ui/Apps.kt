package dev.smallwright.controller.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private const val MINUTE = 60_000L
private const val HOUR = 60 * MINUTE
private const val DAY = 24 * HOUR

/** An app in the list and its place in the project picker. */
internal data class AppLine(val position: Int, val name: String, val row: AppRow)

/**
 * Every app, the one worked on last first. Empty while the rows do not match the picker, which is
 * only until they are read again.
 */
internal fun appLines(ui: UiState): List<AppLine> {
    val names = ui.projectPicker.items
    val rows = ui.apps
    if (rows.size != names.size || rows.indices.any { rows[it].name != names[it] })
        return emptyList()
    return rows
        .mapIndexed { position, row -> AppLine(position, names[position], row) }
        .sortedByDescending { it.row.changedAt }
}

/** How long ago something changed, as short as it can be said. */
internal fun age(changedAt: Long, now: Long): String {
    val passed = (now - changedAt).coerceAtLeast(0)
    return when {
        passed < MINUTE -> "now"
        passed < HOUR -> "${passed / MINUTE} min"
        passed < DAY -> "${passed / HOUR} h"
        passed < 365 * DAY -> "${passed / DAY} d"
        else -> "${passed / (365 * DAY)} y"
    }
}

/** The one or two words at the end of an app's row, and their hue; dim ones have no dot. */
internal fun appState(row: AppRow, live: LiveRun?, now: Long): Pair<String, Color> =
    when (row.state) {
        AppRowState.WORKING ->
            when {
                live?.steps?.lastOrNull()?.kind == StepKind.ASKING -> "Asking" to Ink.waiting
                isBuilding(live?.steps?.lastOrNull()) -> "Building" to Ink.waiting
                else -> "Working" to Ink.waiting
            }
        AppRowState.INSTALL -> "Install" to Ink.prompt
        // An app that is installed and left alone needs no word; the list says when it changed.
        AppRowState.INSTALLED ->
            if (now - row.changedAt < DAY) "Installed" to Ink.done
            else age(row.changedAt, now) to Ink.dim
        AppRowState.IDLE -> age(row.changedAt, now) to Ink.dim
    }

/**
 * Opens the app at [position]. False when the controller refuses to leave the app now open, whose
 * reason then shows over the list; a second tap after the list closed does nothing.
 */
internal fun openApp(ui: UiState, position: Int): Boolean {
    val picker = ui.projectPicker
    if (!ui.appsOpen) return false
    if (position != picker.selectedItemPosition) {
        if (!picker.isEnabled) return false
        picker.select(position)
        if (picker.selectedItemPosition != position) return false
    }
    ui.appsOpen = false
    return true
}

/** Every app with its latest chat and where it stands, and the key that starts a new one. */
@Composable
internal fun AppsPage(ui: UiState) {
    val focus = LocalFocusManager.current
    LaunchedEffect(Unit) { focus.clearFocus() }
    LaunchedEffect(ui.projectPicker.items, ui.live == null, ui.projectPicker.isEnabled) {
        ui.onReadApps.run()
    }
    val earlier = remember { ui.status.getText() }
    val lines = appLines(ui)
    val now = remember(ui.apps) { System.currentTimeMillis() }
    Box(
        Modifier.fillMaxSize()
            .background(Ink.background)
            .windowInsetsPadding(WindowInsets.safeDrawing),
    ) {
        Column(Modifier.fillMaxSize()) {
            Title { ui.settingsOpen = true }
            // Without a worker no app can be built; every other failure belongs to one app's chat.
            if (ui.fix == Fix.REINSTALL_WORKER) FixNeeded(ui)
            else if (ui.status.getText() != earlier) StatusLine(ui)
            WorkerNeeded(ui)
            if (ui.platform != PlatformState.DONE) GetPlatform(ui)
            LazyColumn(
                Modifier.fillMaxWidth().weight(1f),
                contentPadding = PaddingValues(top = 4.dp, bottom = 96.dp),
            ) {
                items(lines, key = { it.position }) { line ->
                    App(
                        line,
                        appState(line.row, ui.live, now),
                        enabled =
                            ui.projectPicker.isEnabled ||
                                line.position == ui.projectPicker.selectedItemPosition,
                    ) {
                        openApp(ui, line.position)
                    }
                }
            }
        }
        NewApp(ui.newProject, Modifier.align(Alignment.BottomEnd))
    }
}

@Composable
private fun Title(onSettings: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(start = 20.dp, end = 6.dp, top = 12.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val style = Type.title.copy(fontSize = 20.sp, lineHeight = 28.sp)
        BasicText(
            ">",
            Modifier.padding(end = 11.dp).clearAndSetSemantics {},
            style = style.copy(color = Ink.prompt),
        )
        BasicText(
            "smallwright",
            Modifier.weight(1f).semantics { heading() },
            style = style.copy(color = Ink.bright),
            maxLines = 1,
        )
        IconKey(Icon.SETTINGS, Labels.SETTINGS, stroke = 1.75f, onClick = onSettings)
    }
}

@Composable
private fun App(
    line: AppLine,
    state: Pair<String, Color>,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val (word, tone) = state
    val quiet = tone == Ink.dim
    Row(
        Modifier.fillMaxWidth()
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .heightIn(min = 72.dp)
            .padding(horizontal = 20.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Tile(line)
        Column(Modifier.weight(1f)) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BasicText(
                    line.name,
                    Modifier.weight(1f),
                    style =
                        Type.title.copy(
                            color = if (quiet || !enabled) Ink.dim else Ink.bright,
                            fontSize = 15.5.sp,
                        ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (!quiet) Dot(tone, Modifier.padding(end = 8.dp))
                    BasicText(word, style = Type.code.copy(color = tone), maxLines = 1)
                }
            }
            if (line.row.chat.isNotEmpty())
                BasicText(
                    line.row.chat,
                    style = Type.small.copy(color = Ink.dim),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
        }
    }
}

private val letterHues =
    listOf(
        Color(0xFF7DCFFF),
        Color(0xFFFF9E64),
        Color(0xFFBB9AF7),
        Ink.done,
        Ink.failed,
    )

/** The installed app's icon, or the first letter of its name in a hue it keeps. */
@Composable
private fun Tile(line: AppLine) {
    val shape = RoundedCornerShape(9.dp)
    val icon = line.row.icon
    if (icon != null) {
        Image(icon.asImageBitmap(), null, Modifier.size(36.dp).clip(shape))
        return
    }
    Box(
        Modifier.size(36.dp).clip(shape).background(Ink.panel).clearAndSetSemantics {},
        contentAlignment = Alignment.Center,
    ) {
        BasicText(
            firstLetter(line.name),
            style =
                Type.title.copy(
                    color = letterHues[Math.floorMod(line.row.id.hashCode(), letterHues.size)],
                    // The tile does not grow with the phone's text size, so its letter does not.
                    fontSize = with(LocalDensity.current) { 17.dp.toSp() },
                    fontWeight = FontWeight.Bold,
                ),
            maxLines = 1,
        )
    }
}

/** The first character a person sees in [name], such as a letter or a whole emoji. */
internal fun firstLetter(name: String): String {
    val text = name.trim()
    if (text.isEmpty()) return ""
    val breaks = java.text.BreakIterator.getCharacterInstance()
    breaks.setText(text)
    return text.substring(0, breaks.next()).uppercase()
}

@Composable
internal fun Dot(tone: Color, modifier: Modifier = Modifier) {
    Box(modifier.size(8.dp).clip(CircleShape).background(tone))
}

@Composable
private fun NewApp(control: Control, modifier: Modifier) {
    Rendered(control)
    val ink = if (control.isEnabled) Ink.background else Ink.off
    Row(
        modifier
            .padding(end = 16.dp, bottom = 20.dp)
            .clip(Corner.panel)
            .background(if (control.isEnabled) Ink.prompt else Ink.panel)
            .clickable(enabled = control.isEnabled, role = Role.Button) { control.onClick.run() }
            .heightIn(min = 56.dp)
            .padding(start = 16.dp, end = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Mark(Icon.PLUS, 20.dp, ink, stroke = 2.4f)
        BasicText(control.label, style = Type.action.copy(color = ink, fontSize = 15.5.sp))
    }
}
