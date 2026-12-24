package dev.smallwright.controller.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** Backup in Settings: when the last one was made, making one, and restoring one. */
@Composable
internal fun BackupSection(ui: UiState) {
    LaunchedEffect(Unit) { ui.onShowBackup.run() }
    Heading("Backup")
    BasicText(
        "One encrypted file with every project's source and the key that lets you update its app. " +
            "Keep it somewhere other than this phone.",
        Modifier.padding(top = 4.dp),
        style = Type.body.copy(color = Ink.dim),
    )
    if (ui.backupLast.isNotEmpty()) {
        BasicText(
            ui.backupLast,
            Modifier.padding(top = 12.dp),
            style = Type.body.copy(color = Ink.text),
        )
    }
    TerminalButton(
        ui.backUp,
        tone = Ink.bright,
        modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
    )
    ToolRow(ui.restoreBackup)
    if (ui.backupResult.isNotEmpty()) {
        BasicText(ui.backupResult, style = Type.small.copy(color = Ink.text))
    }
}
