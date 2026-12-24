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

object Ink {
    val background = Color(0xFF1A1B26)
    val panel = Color(0xFF24283B)

    val raised = Color(0xFF343B58)
    val rule = Color(0xFF636C99)
    val text = Color(0xFFC0CAF5)

    val bright = Color(0xFFDFE5FF)
    val dim = Color(0xFF8A93BE)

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

val Mono =
    FontFamily(
        variable(R.font.cascadia_mono, FontWeight.Normal),
        variable(R.font.cascadia_mono, FontWeight.SemiBold),
        variable(R.font.cascadia_mono, FontWeight.Bold),
    )

val Sans =
    FontFamily(
        variable(R.font.archivo, FontWeight.Normal),
        variable(R.font.archivo, FontWeight.SemiBold),
        variable(R.font.archivo, FontWeight.Bold),
    )

object Type {
    private val mono = TextStyle(fontFamily = Mono, textDirection = TextDirection.Content)
    private val sans = TextStyle(fontFamily = Sans, textDirection = TextDirection.Content)

    val body = sans.copy(fontSize = 16.sp, lineHeight = 24.sp)

    val small = sans.copy(fontSize = 14.sp, lineHeight = 20.sp)

    val strong = body.copy(fontWeight = FontWeight.SemiBold)

    val code = mono.copy(fontSize = 13.sp, lineHeight = 20.sp)

    val line = mono.copy(fontSize = 15.sp, lineHeight = 22.sp)
    val action = mono.copy(fontSize = 14.5.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold)
    val title = mono.copy(fontSize = 16.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold)
    val display = mono.copy(fontSize = 24.sp, lineHeight = 34.sp, fontWeight = FontWeight.SemiBold)
}

internal object Corner {
    val panel = RoundedCornerShape(14.dp)
    val button = RoundedCornerShape(10.dp)
    val row = RoundedCornerShape(8.dp)
}

internal val EaseOut = CubicBezierEasing(0.23f, 1f, 0.32f, 1f)

internal val EaseDrawer = CubicBezierEasing(0.32f, 0.72f, 0f, 1f)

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
