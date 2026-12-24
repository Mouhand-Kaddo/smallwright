package dev.smallwright.controller.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** The one tap that fixes a failed build or installation, by its button label. */
enum class Fix(@JvmField val label: String) {
    ASK_BUILDER("Ask the builder to fix it"),
    BUILD_AGAIN("Build again"),
    REMOVE_OLD_APP("Replace the old copy"),
    REINSTALL_WORKER("Reinstall the build worker"),
    FREE_SPACE("Free up space"),
    CONNECT("Turn on the Internet"),
    GET_PLATFORM(Labels.GET_PLATFORM),
}

/**
 * Why a build or an installation failed and the one tap that fixes it, while there is one. The
 * reason is left out where the chat already ends with it.
 */
@Composable
internal fun FixNeeded(ui: UiState) {
    val fix = ui.fix ?: return
    val reason = ui.status.getText().substringAfter('\n', "")
    val told = !ui.appsOpen && ui.transcript.lastOrNull()?.text == reason
    val button =
        remember(ui, fix) {
            Control(fix.label).apply {
                isEnabled = true
                onClick = Runnable { ui.onFix.accept(fix) }
            }
        }
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(top = 8.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        if (!told)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Dot(Ink.failed, Modifier.padding(top = 6.dp))
                BasicText(reason, style = Type.small.copy(color = Ink.text))
            }
        TerminalButton(button, tone = Ink.prompt)
    }
}
