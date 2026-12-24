package dev.smallwright.controller.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

/** Line icons on a 24-unit grid. [mirrored] ones point the other way when reading right to left. */
internal enum class Icon(val path: String, val mirrored: Boolean = false) {
    BACK("M15 6L9 12L15 18", mirrored = true),
    FOLDED("M9 6L15 12L9 18", mirrored = true),
    OPEN("M6 9L12 15L18 9"),
    PLUS("M12 5V19M5 12H19"),
    CROSS("M7 7L17 17M17 7L7 17"),
    SEND("M12 19V5M6 11L12 5L18 11"),
    MORE("M5 12H5.01M12 12H12.01M19 12H19.01"),
    SETTINGS(
        "M4 7H13.4M18.6 7H20M4 17H5.4M10.6 17H20" +
            "M13.4 7a2.6 2.6 0 1 0 5.2 0a2.6 2.6 0 1 0 -5.2 0" +
            "M5.4 17a2.6 2.6 0 1 0 5.2 0a2.6 2.6 0 1 0 -5.2 0",
    ),
}

/** An [icon] on its own is not read out; the control around it says what it does. */
@Composable
internal fun Mark(
    icon: Icon,
    size: Dp,
    color: Color,
    modifier: Modifier = Modifier,
    stroke: Float = 2f,
) {
    val path = remember(icon) { PathParser().parsePathString(icon.path).toPath() }
    Canvas(modifier.size(size)) {
        val unit = this.size.width / 24f
        val across = if (icon.mirrored && layoutDirection == LayoutDirection.Rtl) -1f else 1f
        scale(across, 1f) {
            scale(unit, unit, pivot = androidx.compose.ui.geometry.Offset.Zero) {
                drawPath(
                    path,
                    color,
                    style = Stroke(stroke, cap = StrokeCap.Round, join = StrokeJoin.Round),
                )
            }
        }
    }
}

/** An icon to tap, read out as [label]. */
@Composable
internal fun IconKey(
    icon: Icon,
    label: String,
    modifier: Modifier = Modifier,
    size: Dp = 24.dp,
    color: Color = Ink.text,
    enabled: Boolean = true,
    stroke: Float = 2f,
    onClick: () -> Unit,
) {
    Box(
        modifier
            .size(48.dp)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Mark(icon, size, if (enabled) color else Ink.off, stroke = stroke)
    }
}
