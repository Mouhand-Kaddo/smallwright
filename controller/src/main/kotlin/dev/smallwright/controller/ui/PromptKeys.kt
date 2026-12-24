package dev.smallwright.controller.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

/** Send, in the prompt's hue once there are words to send. */
@Composable
internal fun SendKey(control: Control, ready: Boolean) {
    val lit = ready && control.isEnabled
    BlockKey(control, Modifier.background(if (lit) Ink.prompt else Ink.raised)) {
        val ink = if (lit) Ink.background else if (control.isEnabled) Ink.text else Ink.off
        Mark(Icon.SEND, 19.dp, ink, stroke = 2.4f)
    }
}

/** Stop, in Send's place while a run goes on. */
@Composable
internal fun StopKey(control: Control) {
    BlockKey(control, Modifier.border(1.5.dp, Ink.failed, Corner.row)) {
        Box(Modifier.size(13.dp).background(Ink.failed))
    }
}

/** A square key read out as its control's label. It gives a little under the finger. */
@Composable
private fun BlockKey(control: Control, face: Modifier, mark: @Composable BoxScope.() -> Unit) {
    Rendered(control)
    val presses = remember { MutableInteractionSource() }
    val pressed by presses.collectIsPressedAsState()
    val scale by
        animateFloatAsState(
            if (pressed) 0.95f else 1f,
            tween(120, easing = EaseOut),
            label = "press",
        )
    Box(
        Modifier.size(48.dp)
            .clickable(
                presses,
                LocalIndication.current,
                enabled = control.isEnabled,
                role = Role.Button,
            ) {
                control.onClick.run()
            }
            .semantics { contentDescription = control.label },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier.size(36.dp)
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                }
                .clip(Corner.row)
                .then(face),
            contentAlignment = Alignment.Center,
            content = mark,
        )
    }
}
