package dev.smallwright.controller.ui

import android.graphics.Bitmap
import android.provider.Settings
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateValue
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.smallwright.controller.PictureShrink
import dev.smallwright.project.ChatStore
import kotlinx.coroutines.delay

/** The chat: your words in bubbles on the right, the builder's steps and replies on the left. */
@Composable
internal fun Conversation(ui: UiState, scroll: ScrollState, modifier: Modifier) {
    val turns = ui.transcript
    val live = ui.live?.takeIf { it.chatId == ui.selectedChatId }
    LaunchedEffect(turns, live, ui.testHandoff.getText()) {
        withFrameNanos {}
        scroll.scrollTo(scroll.maxValue)
    }
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val tall = maxHeight
        Column(
            Modifier.fillMaxWidth()
                .verticalScroll(scroll)
                .heightIn(min = tall)
                .padding(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp, Alignment.Bottom),
        ) {
            if (!ui.openingProject) Feed(ui, turns, live)
        }
    }
}

@Composable
private fun Feed(ui: UiState, turns: List<Turn>, live: LiveRun?) {
    val beside = undoBeside(ui)
    val installed = primaryAction(ui) === ui.acceptTest
    val open = openRound(turns, live != null)
    for ((index, turn) in turns.withIndex()) {
        if (turn.role == "tool" && turns.getOrNull(index - 1)?.role == "tool") continue
        if (installed && turn.role == "status" && turn.text == READY) continue
        key(ui.selectedChatId, index) {
            when (turn.role) {
                "user" -> YourBubble(turn.text.trim(), turn.images)
                "tool" -> {
                    val logs =
                        turns
                            .subList(index, turns.size)
                            .takeWhile { it.role == "tool" }
                            .map {
                                it.text
                            }
                    val steps = remember(logs) { logs.flatMap { StepLog.decode(it) } }
                    PlanChecklist(steps)
                    Work(withoutPlan(steps), ended = true)
                }
                ChatStore.QUESTION -> QuestionTurn(ui, turn.text, index == open)
                ChatStore.UNDO -> UndoNote(turn.text)
                else -> BuilderReply(turn.text)
            }
            if (index == ui.undoUnder && !beside) UndoUnderReply(ui.undo)
        }
    }
    if (live != null) {
        live.request?.let { YourBubble(it.trim(), ui.sending) }
        PlanChecklist(live.steps)
        val steps = withoutPlan(live.steps)
        val latest = steps.lastOrNull()?.takeIf { it.kind != StepKind.SAID }
        Work(if (latest == null) steps else steps.dropLast(1), ended = false)
        latest?.let { StepRow(it) }
        if (live.steps.lastOrNull()?.kind == StepKind.ASKING) LibraryAnswer(ui)
        for (note in ui.waitingNotes) WaitingBubble(note)
    }
    NextStep(ui, beside)
}

@Composable
private fun Work(steps: List<Step>, ended: Boolean) {
    val parts = remember(steps) { splitAtNotes(steps) }
    for ((index, part) in parts.withIndex()) {
        val note = part.singleOrNull()?.takeIf { it.kind == StepKind.SAID }
        if (note != null) YourBubble(note.trace, emptyList())
        else key(index) { StepGroup(part, ended && index == parts.lastIndex) }
    }
}

internal fun splitAtNotes(steps: List<Step>): List<List<Step>> {
    val parts = mutableListOf<List<Step>>()
    var from = 0
    for ((index, step) in steps.withIndex()) {
        if (step.kind != StepKind.SAID) continue
        if (index > from) parts += steps.subList(from, index)
        parts += listOf(step)
        from = index + 1
    }
    if (from < steps.size) parts += steps.subList(from, steps.size)
    return parts
}

@Composable
private fun WaitingBubble(text: String) {
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.End) {
        Box(Modifier.graphicsLayer { alpha = 0.6f }) { YourBubble(text, emptyList()) }
        BasicText(
            "The builder reads this after its current step",
            Modifier.padding(top = 4.dp),
            style = Type.small.copy(color = Ink.dim),
        )
    }
}

@Composable
private fun YourBubble(text: String, images: List<Bitmap>) {
    if (images.isNotEmpty()) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
        ) {
            images.forEachIndexed { index, image ->
                Thumbnail(image, "Picture ${index + 1} you sent")
            }
        }
    }
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
        BasicText(
            text,
            Modifier.widthIn(max = 290.dp)
                .clip(
                    RoundedCornerShape(
                        topStart = 12.dp,
                        topEnd = 12.dp,
                        bottomStart = 12.dp,
                        bottomEnd = 4.dp,
                    ),
                )
                .background(Ink.panel)
                .padding(horizontal = 14.dp, vertical = 9.dp),
            style = Type.body.copy(color = Ink.text),
        )
    }
}

@Composable
internal fun BuilderReply(text: String) {
    Box(Modifier.fillMaxWidth()) {
        Column {
            val blocks = remember(text) { ReplyText.parse(text) }
            for ((index, block) in blocks.withIndex()) {
                val itemAfterItem =
                    block.marker.isNotEmpty() && blocks[maxOf(index - 1, 0)].marker.isNotEmpty()
                Row(
                    Modifier.padding(
                        top = if (index == 0) 0.dp else if (itemAfterItem) 4.dp else 10.dp,
                    ),
                ) {
                    if (block.marker.isNotEmpty()) {
                        BasicText(
                            block.marker,
                            Modifier.padding(end = 8.dp),
                            style = Type.body.copy(color = Ink.dim),
                        )
                    }
                    BasicText(block.text, style = Type.body.copy(color = Ink.text))
                }
            }
        }
    }
}

/** The note left by an undo, quieter than the builder's words. */
@Composable
private fun UndoNote(text: String) {
    BasicText(text, style = Type.small.copy(color = Ink.dim))
}

/** A plain Undo under the summary of the run that made the latest change. */
@Composable
private fun UndoUnderReply(undo: Control) {
    if (!undo.isEnabled) return
    Rendered(undo)
    Box(
        Modifier.snug()
            .offset(x = (-12).dp)
            .clip(Corner.row)
            .semantics { contentDescription = "Undo the builder's last change" }
            .clickable(role = Role.Button) { undo.onClick.run() }
            .heightIn(min = 48.dp)
            .widthIn(min = 48.dp)
            .padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        BasicText("Undo", style = Type.action.copy(color = Ink.dim))
    }
}

/** Finished steps as one line that says what they did; tapping it lists them. */
@Composable
private fun StepGroup(steps: List<Step>, ended: Boolean) {
    if (steps.isEmpty()) return
    val only = steps.singleOrNull()
    if (only != null && (only.kind == StepKind.FAILED || !folds(only))) {
        StepRow(only)
        return
    }
    var open by remember { mutableStateOf(false) }
    val summary = remember(steps, ended) { StepSummaries.of(steps, ended) }
    val picture = steps.lastOrNull { it.picture != null }?.picture
    Column(Modifier.fillMaxWidth()) {
        Row(
            Modifier.snug()
                .clip(Corner.row)
                .semantics { stateDescription = if (open) "expanded" else "collapsed" }
                .clickable(role = Role.Button) { open = !open }
                .heightIn(min = 48.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Dot(if (summary.failure.isEmpty()) Ink.done else Ink.failed)
            BasicText(
                if (only != null) buildAnnotatedString { append(only.text) }
                else
                    buildAnnotatedString {
                        append(summary.done)
                        if (summary.done.isNotEmpty() && summary.failure.isNotEmpty()) append(", ")
                        withStyle(SpanStyle(color = Ink.failed)) { append(summary.failure) }
                    },
                Modifier.weight(1f, fill = false),
                style = Type.code.copy(color = Ink.dim),
            )
            FoldMark(open)
        }
        AnimatedVisibility(open, enter = Reveal, exit = Fold) {
            Column(
                Modifier.padding(start = 18.dp, top = 4.dp, bottom = 4.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (only != null) StepDetail(only) else steps.forEach { StepRow(it) }
            }
        }
        if (picture != null)
            AnimatedVisibility(!open, enter = Reveal, exit = Fold) { LookPicture(picture) }
    }
}

/**
 * Takes less room in the feed than the finger gets: a line keeps its 48 dp to tap, and the 10 dp
 * above and below its words reach into the gaps between messages.
 */
internal fun Modifier.snug(): Modifier = layout { measurable, constraints ->
    val line = measurable.measure(constraints)
    val reach = 10.dp.roundToPx()
    layout(line.width, (line.height - 2 * reach).coerceAtLeast(0)) { line.place(0, -reach) }
}

/** Whether a step on its own has more to show than its one line. */
private fun folds(step: Step): Boolean =
    step.detail.isNotEmpty() || step.trace.isNotEmpty() || step.picture != null

/** Whether a step is the phone building the app. */
internal fun isBuilding(step: Step?): Boolean =
    step?.kind == StepKind.RUNNING && step.text == "Building on this phone"

/** A dot in the step's hue, its words, and what else it has to show under them. */
@Composable
private fun StepRow(step: Step) {
    val tone =
        when (step.kind) {
            StepKind.THINKING,
            StepKind.RUNNING,
            StepKind.ASKING -> Ink.waiting
            StepKind.CALLED,
            StepKind.SAID,
            StepKind.PLAN -> Ink.prompt
            StepKind.DONE -> Ink.done
            StepKind.FAILED -> Ink.failed
        }
    val working = step.kind == StepKind.THINKING || step.kind == StepKind.RUNNING
    Marked(tone, pulse = working) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            BasicText(
                step.text,
                style =
                    if (working || step.kind == StepKind.ASKING)
                        Type.code.copy(color = Ink.text, fontSize = 14.sp)
                    else Type.code.copy(color = Ink.dim),
            )
            StepDetail(step)
            if (isBuilding(step)) BuildingBlocks(Modifier.padding(top = 10.dp))
        }
    }
}

/**
 * A step's detail, the model's thinking and the picture of the app, whichever it has. A detail
 * longer than three lines is cut there; tapping it shows all of it.
 */
@Composable
private fun StepDetail(step: Step) {
    var full by remember { mutableStateOf(false) }
    var clipped by remember { mutableStateOf(false) }
    if (step.detail.isNotEmpty()) {
        BasicText(
            step.detail,
            if (clipped || full)
                Modifier.semantics { stateDescription = if (full) "expanded" else "collapsed" }
                    .clickable(role = Role.Button) { full = !full }
                    .heightIn(min = 48.dp)
            else Modifier,
            style = Type.code.copy(color = Ink.dim),
            overflow = TextOverflow.Ellipsis,
            maxLines = if (full) Int.MAX_VALUE else 3,
            onTextLayout = { if (!full) clipped = it.hasVisualOverflow },
        )
    }
    if (step.trace.isNotEmpty()) ThinkingTrace(step.trace, live = step.kind == StepKind.THINKING)
    step.picture?.let { LookPicture(it) }
}

private const val BLOCKS = 20
private const val LIT = 6

/**
 * A build under way: a run of lit blocks that crosses the row and starts over. The compiler does
 * not say how far it is, so neither do these. They stand still when animations are off.
 */
@Composable
private fun BuildingBlocks(modifier: Modifier = Modifier) {
    val at =
        if (animationsOn()) {
            rememberInfiniteTransition(label = "build")
                .animateValue(
                    0,
                    BLOCKS + LIT,
                    Int.VectorConverter,
                    infiniteRepeatable(tween(1800, easing = LinearEasing)),
                    label = "blocks",
                )
        } else null
    Blocks(BLOCKS, modifier) { index ->
        val front = at?.value ?: LIT
        if (index in front - LIT until front) Ink.waiting else Ink.panel
    }
}

/** [count] blocks across the row, each in the hue [tone] gives it. Not read out. */
@Composable
internal fun Blocks(count: Int, modifier: Modifier = Modifier, tone: (Int) -> Color) {
    Canvas(modifier.fillMaxWidth().height(12.dp)) {
        val gap = 3.dp.toPx()
        val width = (size.width - gap * (count - 1)) / count
        for (index in 0 until count) {
            val place = if (layoutDirection == LayoutDirection.Rtl) count - 1 - index else index
            drawRect(tone(index), Offset(place * (width + gap), 0f), Size(width, size.height))
        }
    }
}

/** The picture of the app a look sent to the model, small and whole. */
@Composable
private fun LookPicture(jpeg: ByteArray) {
    val image = remember(jpeg) { PictureShrink.thumbnail(jpeg) } ?: return
    Image(
        image.asImageBitmap(),
        "The picture of the app the builder sent",
        Modifier.padding(top = 6.dp).height(200.dp).clip(Corner.row),
        contentScale = ContentScale.Fit,
    )
}

/**
 * The model's thinking in dim text, folded to two lines: its opening ones once finished, its newest
 * while the model still thinks. Tapping opens or folds it.
 */
@Composable
private fun ThinkingTrace(trace: String, live: Boolean) {
    var open by remember { mutableStateOf(false) }
    val style = Type.small.copy(color = Ink.dim)
    Box(
        Modifier.clip(Corner.row)
            .semantics {
                contentDescription = traceDescription(trace, open, live)
                stateDescription = if (open) "expanded" else "collapsed"
            }
            .clickable(
                role = Role.Button,
                onClickLabel = if (open) "Fold the thinking" else "Show all the thinking",
            ) {
                open = !open
            }
            .heightIn(min = 48.dp),
    ) {
        if (live && !open) {
            val twoLines = with(LocalDensity.current) { (style.lineHeight * 2).toDp() }
            Box(
                Modifier.heightIn(max = twoLines).clipToBounds(),
                contentAlignment = Alignment.BottomStart,
            ) {
                BasicText(
                    newestPart(trace),
                    Modifier.wrapContentHeight(Alignment.Bottom, unbounded = true),
                    style = style,
                )
            }
        } else {
            BasicText(
                trace,
                style = style,
                overflow = TextOverflow.Ellipsis,
                maxLines = if (open) Int.MAX_VALUE else 2,
            )
        }
    }
}

/** Enough of the end of a trace to fill two lines, so a long live trace is cheap to lay out. */
private fun newestPart(trace: String): String {
    if (trace.length <= 400) return trace
    var start = trace.length - 400
    if (Character.isLowSurrogate(trace[start])) start++
    return trace.substring(start)
}

/**
 * What a screen reader says for a trace: all of it when open; folded, its opening words, or its
 * newest while the model still thinks.
 */
@JvmOverloads
fun traceDescription(trace: String, open: Boolean, live: Boolean = false): String {
    if (open) return "Thinking: $trace"
    val count = trace.codePointCount(0, trace.length)
    val shown = count.coerceAtMost(160)
    if (live) {
        val start = trace.offsetByCodePoints(0, count - shown)
        return "Thinking so far: " + (if (start > 0) "…" else "") + trace.substring(start)
    }
    val end = trace.offsetByCodePoints(0, shown)
    return "Thinking, folded: " + trace.substring(0, end) + if (end < trace.length) "…" else ""
}

@Composable
private fun LibraryAnswer(ui: UiState) {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        TerminalButton(ui.addLibrary, tone = Ink.prompt)
        TerminalButton(ui.skipLibrary, tone = Ink.text)
    }
}

@Composable
private fun Marked(tone: Color, pulse: Boolean = false, content: @Composable () -> Unit) {
    val alpha =
        if (pulse && animationsOn()) {
            rememberInfiniteTransition(label = "pulse")
                .animateFloat(
                    1f,
                    0.3f,
                    infiniteRepeatable(
                        tween(700, easing = FastOutSlowInEasing),
                        RepeatMode.Reverse,
                    ),
                    label = "dot",
                )
        } else null
    Row(Modifier.fillMaxWidth()) {
        Box(
            Modifier.padding(top = 6.dp, end = 10.dp).graphicsLayer {
                this.alpha = alpha?.value ?: 1f
            },
        ) {
            Dot(tone)
        }
        content()
    }
}

/** "", ".", "..", "..." in turn, padded so the line does not shift; static when motion is off. */
@Composable
internal fun movingDots(): String {
    if (!animationsOn()) return "..."
    val count by
        produceState(0) {
            while (true) {
                delay(400)
                value = (value + 1) % 4
            }
        }
    return ".".repeat(count).padEnd(3)
}

@Composable
internal fun animationsOn(): Boolean {
    val context = LocalContext.current
    return remember {
        Settings.Global.getFloat(
            context.contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            1f,
        ) > 0f
    }
}

/** The one thing to do next, or null when the prompt is it. The harness state decides. */
internal fun primaryAction(ui: UiState): Control? =
    when {
        ui.acceptTest.isEnabled -> ui.acceptTest
        ui.install.isEnabled -> ui.install
        ui.build.isEnabled && ui.build.label != Labels.BUILD_SOURCE -> ui.build
        else -> null
    }

/**
 * Whether there are words to send. Send is then the next step and the state's action steps back.
 */
internal fun typing(ui: UiState): Boolean = ui.modelRequest.getText().isNotBlank()

/**
 * Whether Undo stands beside Install: the app just built is the change it would undo. Otherwise it
 * stays under the reply it belongs to.
 */
internal fun undoBeside(ui: UiState): Boolean =
    ui.live == null &&
        ui.undo.isEnabled &&
        primaryAction(ui) === ui.install &&
        ui.undoUnder >= 0 &&
        ui.transcript.drop(ui.undoUnder + 1).none { it.role == "user" }

/** What a finished build leaves in the chat; once the app is installed, the next step says more. */
private const val READY = "Your app is ready."

/** What the project waits for: its one main action, with Open or Undo beside it. */
@Composable
private fun NextStep(ui: UiState, undo: Boolean) {
    val main = primaryAction(ui)
    if (main == null && !ui.openApp.isEnabled) return
    Column(verticalArrangement = Arrangement.spacedBy(20.dp)) {
        if (main === ui.acceptTest)
            BasicText(
                "Installed. Try it, then tell me what to change.",
                style = Type.body.copy(color = Ink.text),
            )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            // Words to send or a failure to fix come first; the action then steps back.
            val next = !typing(ui) && ui.fix == null
            if (main != null) TerminalButton(main, tone = if (next) Ink.prompt else Ink.text)
            if (ui.openApp.isEnabled) TerminalButton(ui.openApp, tone = Ink.text)
            if (undo) UndoBeside(ui.undo)
        }
    }
}

@Composable
private fun UndoBeside(undo: Control) {
    Rendered(undo)
    val short = remember { Control("Undo").apply { isEnabled = true } }
    short.onClick = Runnable { undo.onClick.run() }
    TerminalButton(
        short,
        tone = Ink.text,
        modifier = Modifier.semantics { contentDescription = "Undo the builder's last change" },
    )
}

/** A picture as a small square, read out as [description]. */
@Composable
internal fun Thumbnail(image: Bitmap, description: String) {
    Image(
        image.asImageBitmap(),
        description,
        Modifier.size(64.dp).clip(Corner.row),
        contentScale = ContentScale.Crop,
    )
}
