package dev.smallwright.controller.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.interaction.FocusInteraction
import androidx.compose.foundation.interaction.HoverInteraction
import androidx.compose.foundation.interaction.Interaction
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.smallwright.controller.R
import kotlinx.coroutines.launch

/**
 * The terminal palette. Every hue carries one meaning; only the letters that stand in for an app's
 * icon use hues freely, to tell apps apart.
 */
object Ink {
    val background = Color(0xFF1A1B26)
    val panel = Color(0xFF24283B)

    /** A picked row or an idle key, one step above [panel]. */
    val raised = Color(0xFF343B58)
    val rule = Color(0xFF636C99)
    val text = Color(0xFFC0CAF5)

    /** Names and headings. */
    val bright = Color(0xFFDFE5FF)
    val dim = Color(0xFF8A93BE)

    /** Words and marks of something that cannot be used now. */
    val off = Color(0x808A93BE)
    val prompt = Color(0xFF7AA2F7)
    val done = Color(0xFF9ECE6A)
    val waiting = Color(0xFFE0AF68)
    val failed = Color(0xFFF7768E)
}

@OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)
private fun variable(font: Int, weight: FontWeight) =
    Font(
        resId = font,
        weight = weight,
        variationSettings = FontVariation.Settings(FontVariation.weight(weight.weight)),
    )

/** The terminal's own words: app names, titles, buttons, states, build lines and the prompt. */
val Mono =
    FontFamily(
        variable(R.font.cascadia_mono, FontWeight.Normal),
        variable(R.font.cascadia_mono, FontWeight.SemiBold),
        variable(R.font.cascadia_mono, FontWeight.Bold),
    )

/** Whole sentences, which are easier to read in a proportional face. */
val Sans =
    FontFamily(
        variable(R.font.archivo, FontWeight.Normal),
        variable(R.font.archivo, FontWeight.SemiBold),
        variable(R.font.archivo, FontWeight.Bold),
    )

/**
 * Two families: [Sans] for sentences, [Mono] for everything the terminal says. Each paragraph takes
 * its direction from its first letters, so English reads left to right and Arabic right to left
 * whichever way the phone lays out the screen.
 */
object Type {
    private val mono = TextStyle(fontFamily = Mono, textDirection = TextDirection.Content)
    private val sans = TextStyle(fontFamily = Sans, textDirection = TextDirection.Content)

    /** A sentence, and the size of the chat. */
    val body = sans.copy(fontSize = 16.sp, lineHeight = 24.sp)

    /** A sentence beside something more important. */
    val small = sans.copy(fontSize = 14.sp, lineHeight = 20.sp)

    /** A question or a section's name. */
    val strong = body.copy(fontWeight = FontWeight.SemiBold)

    /** A state, a step or a detail. */
    val code = mono.copy(fontSize = 13.sp, lineHeight = 20.sp)

    /** A row to tap, an answer or a field. */
    val line = mono.copy(fontSize = 15.sp, lineHeight = 22.sp)
    val action = mono.copy(fontSize = 14.5.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold)
    val title = mono.copy(fontSize = 16.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold)
    val display = mono.copy(fontSize = 24.sp, lineHeight = 34.sp, fontWeight = FontWeight.SemiBold)
}

/** Corners: a page's panels and the prompt, buttons, then rows and keys. */
internal object Corner {
    val panel = RoundedCornerShape(14.dp)
    val button = RoundedCornerShape(10.dp)
    val row = RoundedCornerShape(8.dp)
}

/** Fast at the start, so motion answers the touch at once. For things arriving or leaving. */
internal val EaseOut = CubicBezierEasing(0.23f, 1f, 0.32f, 1f)

/** Steep then settling, like a sheet sliding in from a screen edge. */
internal val EaseDrawer = CubicBezierEasing(0.32f, 0.72f, 0f, 1f)

/** How a folded list opens under the row that was tapped, and folds back into it. */
internal val Reveal =
    expandVertically(tween(200, easing = EaseOut), Alignment.Top) +
        fadeIn(tween(200, easing = EaseOut))
internal val Fold =
    shrinkVertically(tween(150, easing = EaseOut), Alignment.Top) +
        fadeOut(tween(150, easing = EaseOut))

@Composable
fun TerminalTheme(content: @Composable () -> Unit) =
    CompositionLocalProvider(LocalIndication provides PressWash, content = content)

private const val PRESSED = 0.12f
private const val FOCUSED = 0.08f

/**
 * Lightens whatever is pressed: at once when the finger lands, fading out over 150 ms as it lifts.
 * Focus and hover leave a fainter wash, for keyboards and mice.
 */
private data object PressWash : IndicationNodeFactory {
    override fun create(interactionSource: InteractionSource): DelegatableNode =
        PressWashNode(interactionSource)
}

private class PressWashNode(private val interactions: InteractionSource) :
    Modifier.Node(), DrawModifierNode {
    private val wash = Animatable(0f)

    override fun onAttach() {
        coroutineScope.launch {
            val held = mutableListOf<Interaction>()
            interactions.interactions.collect { interaction ->
                when (interaction) {
                    is PressInteraction.Press,
                    is FocusInteraction.Focus,
                    is HoverInteraction.Enter -> held += interaction
                    is PressInteraction.Release -> held -= interaction.press
                    is PressInteraction.Cancel -> held -= interaction.press
                    is FocusInteraction.Unfocus -> held -= interaction.focus
                    is HoverInteraction.Exit -> held -= interaction.enter
                }
                val target =
                    when {
                        held.any { it is PressInteraction.Press } -> PRESSED
                        held.isNotEmpty() -> FOCUSED
                        else -> 0f
                    }
                launch {
                    if (target >= wash.value) wash.snapTo(target)
                    else wash.animateTo(target, tween(150, easing = EaseOut))
                }
            }
        }
    }

    override fun ContentDrawScope.draw() {
        drawContent()
        if (wash.value > 0f) drawRect(Ink.text, alpha = wash.value)
    }
}
