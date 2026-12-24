package dev.smallwright.controller.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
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

/** Shown under the message about a failure while one tap can fix it. */
@Composable
internal fun FixNeeded(ui: UiState) {
    val fix = ui.fix ?: return
    BasicText(
        "${fix.label}  >",
        Modifier.fillMaxWidth()
            .clickable(role = Role.Button) { ui.onFix.accept(fix) }
            .heightIn(min = 48.dp)
            .padding(horizontal = 20.dp, vertical = 14.dp),
        style = Type.body.copy(color = Ink.waiting),
    )
}
