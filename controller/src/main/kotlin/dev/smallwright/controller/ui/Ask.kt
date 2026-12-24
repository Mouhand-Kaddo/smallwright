package dev.smallwright.controller.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import java.util.function.BooleanSupplier

class Phrase(val label: String) {
    val field = TextBox()
    var problem by mutableStateOf("")
}

class Ask
private constructor(
    val title: String,
    val message: String,
    val action: String?,
    val phrases: List<Phrase>,
    private val accepts: BooleanSupplier,
) {
    constructor(
        title: String,
        message: String,
        action: String,
        onAction: Runnable,
    ) : this(
        title,
        message,
        action,
        emptyList(),
        BooleanSupplier {
            onAction.run()
            true
        },
    )

    var refusal = "Cancel"
        private set

    var detail = ""
        private set

    var destroys = false
        private set

    private var onDismiss = Runnable {}

    fun orElse(label: String) = apply { refusal = label }

    fun showing(text: String) = apply { detail = text }

    fun destroying() = apply { destroys = true }

    fun otherwise(action: Runnable) = apply { onDismiss = action }

    internal fun accept(): Boolean {
        phrases.forEach { it.problem = "" }
        return accepts.asBoolean
    }

    internal fun dismiss() = onDismiss.run()

    internal fun forget() = phrases.forEach { it.field.clear() }

    companion object {
        @JvmStatic
        fun reading(title: String, message: String, text: String) =
            Ask(title, message, null, emptyList(), BooleanSupplier { true })
                .orElse("Close")
                .showing(text)

        @JvmStatic
        fun phrases(
            title: String,
            message: String,
            action: String,
            phrases: List<Phrase>,
            accepts: BooleanSupplier,
        ) = Ask(title, message, action, phrases, accepts)
    }
}

private val Scrim = Color(0xC70E0F17)

@Composable
internal fun AskPanel(ui: UiState, ask: Ask) {
    val focus = LocalFocusManager.current
    val moves = animationsOn()
    val shown = remember(ask) { Animatable(if (moves) 0f else 1f) }
    LaunchedEffect(ask) {
        focus.clearFocus()
        shown.animateTo(1f, tween(160, easing = EaseOut))
    }
    BackHandler { ui.dismissAsk() }
    Box(
        Modifier.fillMaxSize()
            .graphicsLayer { alpha = shown.value }
            .background(Scrim)
            .pointerInput(ask) { detectTapGestures { ui.dismissAsk() } }
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .imePadding()
            .padding(horizontal = 20.dp, vertical = 16.dp),
        Alignment.Center,
    ) {
        Column(
            Modifier.widthIn(max = 420.dp)
                .fillMaxWidth()
                .graphicsLayer {
                    scaleX = 0.96f + 0.04f * shown.value
                    scaleY = scaleX
                }
                .clip(Corner.panel)
                .background(Ink.panel)
                .pointerInput(Unit) { detectTapGestures {} }
                .semantics { paneTitle = ask.title }
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            Column(
                Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                BasicText(
                    ask.title,
                    Modifier.semantics { heading() },
                    style = Type.title.copy(color = Ink.bright),
                )
                if (ask.message.isNotEmpty())
                    BasicText(ask.message, style = Type.body.copy(color = Ink.text))
                if (ask.detail.isNotEmpty()) Detail(ask.detail)
                ask.phrases.forEach { PhraseInput(it) }
            }
            Answers(ui, ask)
        }
    }
}

@Composable
private fun Detail(text: String) {
    SelectionContainer(
        Modifier.fillMaxWidth().clip(Corner.button).background(Ink.background).padding(14.dp),
    ) {
        BasicText(text, style = Type.code.copy(color = Ink.text))
    }
}

@Composable
private fun PhraseInput(phrase: Phrase) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        BasicText(
            phrase.label,
            Modifier.clearAndSetSemantics {},
            style = Type.small.copy(color = Ink.dim),
        )
        TerminalField(
            phrase.field,
            Modifier.semantics {
                contentDescription = phrase.label
                if (phrase.problem.isNotEmpty()) error(phrase.problem)
            },
            secret = true,
            fill = Ink.background,
        )
        if (phrase.problem.isNotEmpty())
            BasicText(phrase.problem, style = Type.small.copy(color = Ink.failed))
    }
}

@Composable
private fun Answers(ui: UiState, ask: Ask) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (ask.action != null)
            TerminalButton(
                remember(ask) { answer(ask.action) { ui.acceptAsk() } },
                if (ask.destroys) Ink.failed else Ink.prompt,
                Modifier.fillMaxWidth(),
                filled = true,
            )
        TerminalButton(
            remember(ask) { answer(ask.refusal) { ui.dismissAsk() } },
            Ink.bright,
            Modifier.fillMaxWidth(),
        )
    }
}

private fun answer(label: String, onClick: Runnable) =
    Control(label).apply {
        isEnabled = true
        this.onClick = onClick
    }
