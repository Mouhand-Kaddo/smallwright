package dev.smallwright.controller.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicSecureTextField
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun ControllerScreen(ui: UiState) {
    TerminalTheme {
        Box(Modifier.fillMaxSize().background(Ink.background)) {
            val transcriptScroll = rememberScrollState()
            val onboarding = ui.onboarding
            val asked = ui.asked
            Box(if (asked != null) Modifier.clearAndSetSemantics {} else Modifier) {
                when {
                    onboarding != null -> Onboarding(ui, onboarding)
                    ui.modelPageOpen -> ModelPage(ui)
                    ui.toolsOpen -> ToolsPage(ui)
                    ui.settingsOpen -> SettingsPage(ui)
                    else -> AppsOrChat(ui, transcriptScroll)
                }
            }
            if (asked != null) AskPanel(ui, asked)
        }
    }
}

@Composable
private fun AppsOrChat(ui: UiState, transcriptScroll: ScrollState) {
    if (!animationsOn()) {
        if (ui.appsOpen) AppsPage(ui) else ChatPage(ui, transcriptScroll)
        return
    }
    AnimatedContent(
        ui.appsOpen,
        transitionSpec = {
            val apart = { width: Int -> width / 12 }
            val towards =
                if (targetState) AnimatedContentTransitionScope.SlideDirection.End
                else AnimatedContentTransitionScope.SlideDirection.Start
            (slideIntoContainer(towards, tween(220, easing = EaseOut), apart) +
                    fadeIn(tween(160, easing = EaseOut)))
                .togetherWith(fadeOut(tween(90, easing = LinearEasing)))
        },
        label = "page",
    ) { apps ->
        if (apps) AppsPage(ui) else ChatPage(ui, transcriptScroll)
    }
}

@Composable
private fun ChatPage(ui: UiState, transcriptScroll: ScrollState) {
    BackHandler { ui.appsOpen = true }
    Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).imePadding()) {
        Column(
            Modifier.fillMaxSize()
                .then(if (ui.chatsOpen) Modifier.clearAndSetSemantics {} else Modifier),
        ) {
            ChatHeader(ui)
            if (ui.fix == null) StatusLine(ui)
            WorkerNeeded(ui)
            if (
                ui.platformNeededNote &&
                    ui.platform != PlatformState.DONE &&
                    ui.fix != Fix.GET_PLATFORM
            )
                GetPlatform(ui)
            if (nothingSaid(ui)) {
                FirstQuestion(ui, Modifier.weight(1f))
                ModelLine(ui, Modifier.padding(start = 18.dp))
            } else {
                Conversation(ui, transcriptScroll, Modifier.weight(1f))
            }
            FixNeeded(ui)
            PromptLine(ui)
        }
        if (ui.chatsOpen) ChatSwitcher(ui)
    }
}

internal fun nothingSaid(ui: UiState): Boolean =
    ui.transcript.isEmpty() && ui.live == null && !ui.openingProject

@Composable
private fun FirstQuestion(ui: UiState, modifier: Modifier) {
    val waiting = awaitsInstallOrTest(ui)
    Column(
        modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp),
        Arrangement.Center,
    ) {
        BasicText(
            if (waiting || ui.chatPicker.items.size > 1) "What should\nwe change?"
            else "What should\nwe build?",
            Modifier.padding(bottom = 40.dp).semantics { heading() },
            style = Type.display.copy(color = Ink.bright),
        )
        if (waiting) NextStep(ui, undo = false)
    }
}

@Composable
private fun ChatHeader(ui: UiState) {
    val picker = ui.projectPicker
    val name = picker.items.getOrNull(picker.selectedItemPosition) ?: "no project"
    val chats = ui.chatPicker
    val chat = if (ui.openingProject) null else chats.items.getOrNull(chats.selectedItemPosition)
    Row(
        Modifier.fillMaxWidth()
            .heightIn(min = 64.dp)
            .padding(horizontal = 6.dp)
            .padding(top = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconKey(Icon.BACK, Labels.APPS) { ui.appsOpen = true }
        Column(
            Modifier.weight(1f)
                .clip(Corner.row)
                .clickable(role = Role.Button, onClickLabel = Labels.SWITCH_CHAT) {
                    ui.chatsOpen = true
                }
                .heightIn(min = 48.dp),
            verticalArrangement = Arrangement.Center,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                BasicText(
                    name,
                    Modifier.weight(1f, fill = false),
                    style = Type.title.copy(color = Ink.bright),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Mark(Icon.OPEN, 16.dp, Ink.dim, Modifier.padding(start = 6.dp))
            }
            if (chat != null)
                BasicText(
                    chat,
                    style = Type.code.copy(color = Ink.dim),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
        }
        IconKey(Icon.MORE, Labels.TOOLS, stroke = 3.6f) { ui.toolsOpen = true }
    }
}

@Composable
internal fun StatusLine(ui: UiState) {
    val message = ui.status.getText().substringAfter('\n', "")
    if (message.isBlank() || isRoutine(message)) return
    BasicText(
        message,
        Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(top = 4.dp, bottom = 12.dp),
        style = Type.small.copy(color = Ink.dim),
    )
}

fun isRoutine(message: String): Boolean =
    message == "Opening saved project and checking recovery..." ||
        message == "Connecting to isolated compiler worker..." ||
        message == Labels.READY_TO_BUILD ||
        message.startsWith("Project: ") &&
            (message.endsWith(" ready.") || message.endsWith("; connecting to compiler."))

@Composable
internal fun WorkerNeeded(ui: UiState) {
    val label =
        when (ui.worker) {
            WorkerState.MISSING -> Labels.INSTALL_WORKER
            WorkerState.OUTDATED -> Labels.UPDATE_WORKER
            WorkerState.READY,
            WorkerState.OTHER_KEY -> return
        }
    Needed(label) { ui.onInstallWorker.run() }
}

@Composable
internal fun GetPlatform(ui: UiState) {
    Needed(Labels.GET_PLATFORM) { ui.onboarding = OnboardingStep.PLATFORM }
}

@Composable
private fun Needed(label: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 48.dp)
            .padding(horizontal = 20.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Dot(Ink.waiting)
        BasicText(label, Modifier.weight(1f, false), style = Type.line.copy(color = Ink.waiting))
        Mark(Icon.FOLDED, 16.dp, Ink.waiting)
    }
}

@Composable
internal fun FoldMark(open: Boolean, modifier: Modifier = Modifier) {
    Mark(if (open) Icon.OPEN else Icon.FOLDED, 14.dp, Ink.dim, modifier)
}

@Composable
private fun PromptLine(ui: UiState) {
    val hint = if (nothingSaid(ui)) FIRST_HINT else HINT
    SideEffect { ui.modelRequest.hint = hint }
    Column(
        Modifier.fillMaxWidth()
            .padding(start = 12.dp, end = 12.dp, bottom = 16.dp)
            .clip(Corner.panel)
            .background(Ink.panel),
    ) {
        Attachments(ui)
        Row(
            Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(start = 16.dp, end = 5.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            Row(Modifier.weight(1f).padding(vertical = 13.dp)) {
                BasicText(
                    ">",
                    Modifier.padding(top = 1.dp, end = 10.dp).clearAndSetSemantics {},
                    style =
                        Type.title.copy(
                            color = Ink.prompt,
                            fontSize = 18.sp,
                            lineHeight = 30.sp,
                        ),
                )
                Box(Modifier.weight(1f)) {
                    TerminalField(ui.modelRequest, minLines = 1, prompt = true)
                }
            }
            IconKey(
                Icon.PLUS,
                ui.attachImages.label,
                Modifier.padding(bottom = 4.dp),
                size = 21.dp,
                color = Ink.dim,
                enabled = ui.attachImages.isEnabled,
                stroke = 1.75f,
            ) {
                ui.attachImages.onClick.run()
            }
            Box(Modifier.padding(bottom = 4.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (ui.stop.isEnabled) StopKey(ui.stop)
                    if (!ui.stop.isEnabled || ui.generate.isEnabled && typing(ui))
                        SendKey(ui.generate, ready = typing(ui))
                }
            }
        }
    }
}

private const val HINT = "Message"
private const val FIRST_HINT = "Describe your app"

@Composable
internal fun ModelLine(ui: UiState, modifier: Modifier = Modifier) {
    val style = Type.code.copy(color = Ink.dim)
    Row(
        modifier
            .clip(Corner.row)
            .clickable(role = Role.Button, onClickLabel = "Change model") {
                ui.modelPageOpen = true
            }
            .heightIn(min = 48.dp)
            .padding(horizontal = 10.dp),
        horizontalArrangement = Arrangement.Absolute.Left,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicText(
            ui.model.shortName(),
            Modifier.weight(1f, fill = false),
            style = style,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        val rest =
            (if (ui.model.isFree()) " (free)" else "") +
                if (ui.model.reasoning) ", " + ui.reasoning.label() else ""
        if (rest.isNotEmpty()) BasicText(rest, style = style, maxLines = 1)
        Mark(Icon.OPEN, 14.dp, Ink.dim, Modifier.padding(start = 5.dp))
    }
}

@Composable
internal fun ChoiceRow(labels: List<String>, picked: Int, onPick: (Int) -> Unit) {
    Row(
        Modifier.fillMaxWidth()
            .padding(horizontal = 20.dp)
            .clip(Corner.button)
            .background(Ink.panel)
            .padding(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        labels.forEachIndexed { index, label ->
            val current = index == picked
            Box(
                Modifier.weight(1f)
                    .clip(Corner.row)
                    .then(if (current) Modifier.background(Ink.raised) else Modifier)
                    .selectable(selected = current, role = Role.RadioButton) { onPick(index) }
                    .heightIn(min = 48.dp)
                    .padding(horizontal = 4.dp),
                contentAlignment = Alignment.Center,
            ) {
                BasicText(
                    label,
                    style =
                        Type.code.copy(
                            color = if (current) Ink.bright else Ink.text,
                            textAlign = TextAlign.Center,
                        ),
                    maxLines = 1,
                    autoSize = TextAutoSize.StepBased(8.sp, Type.code.fontSize, 0.5.sp),
                )
            }
        }
    }
}

@Composable
private fun Attachments(ui: UiState) {
    if (ui.attachments.isEmpty()) return
    Row(
        Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        ui.attachments.forEachIndexed { index, image ->
            Box {
                Thumbnail(image, "Picture ${index + 1}")
                Box(
                    Modifier.align(Alignment.TopEnd)
                        .size(48.dp)
                        .clickable(enabled = ui.modelRequest.isEnabled, role = Role.Button) {
                            ui.onRemoveAttachment.accept(index)
                        }
                        .semantics { contentDescription = Labels.REMOVE_PICTURE + " ${index + 1}" }
                        .padding(4.dp),
                    contentAlignment = Alignment.TopEnd,
                ) {
                    Box(
                        Modifier.size(22.dp).clip(CircleShape).background(Ink.background),
                        contentAlignment = Alignment.Center,
                    ) {
                        Mark(Icon.CROSS, 16.dp, Ink.text)
                    }
                }
            }
        }
    }
}

@Composable
fun TerminalButton(
    control: Control,
    tone: Color,
    modifier: Modifier = Modifier,
    outlined: Boolean = true,
    filled: Boolean = tone == Ink.prompt && outlined,
) {
    Rendered(control)
    val fill =
        if (!control.isEnabled) Ink.panel
        else if (filled) tone else if (tone == Ink.bright) Ink.raised else Ink.panel
    val color = if (!control.isEnabled) Ink.off else if (filled) Ink.background else tone
    Box(
        modifier
            .clip(Corner.button)
            .then(if (outlined) Modifier.background(fill) else Modifier)
            .clickable(enabled = control.isEnabled, role = Role.Button) { control.onClick.run() }
            .heightIn(min = 48.dp)
            .padding(horizontal = 18.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        BasicText(
            control.label,
            style = Type.action.copy(color = color, textAlign = TextAlign.Center),
        )
    }
}

@Composable
fun TerminalField(
    field: TextBox,
    modifier: Modifier = Modifier,
    minLines: Int = 1,
    maxLines: Int = 8,
    prompt: Boolean = false,
    secret: Boolean = false,
    keyboard: KeyboardType = KeyboardType.Text,
    fill: Color = Ink.panel,
) {
    val style = Type.line.copy(color = if (field.isEnabled) Ink.text else Ink.dim)
    val decorator =
        androidx.compose.foundation.text.input.TextFieldDecorator { inner ->
            Box(
                if (prompt) modifier.padding(vertical = 4.dp)
                else
                    modifier
                        .clip(Corner.button)
                        .background(fill)
                        .heightIn(min = 48.dp)
                        .padding(horizontal = 14.dp, vertical = 13.dp),
            ) {
                if (field.getText().isEmpty()) {
                    Row {
                        if (prompt) BlockCursor(blink = field.isEnabled)
                        BasicText(field.hint, style = style.copy(color = Ink.dim))
                    }
                }
                inner()
            }
        }
    if (secret) {
        BasicSecureTextField(
            state = field.state,
            modifier = Modifier.fillMaxWidth(),
            enabled = field.isEnabled,
            textStyle = style,
            cursorBrush = SolidColor(Ink.prompt),
            textObfuscationMode = TextObfuscationMode.RevealLastTyped,
            decorator = decorator,
        )
    } else {
        BasicTextField(
            state = field.state,
            modifier = Modifier.fillMaxWidth(),
            enabled = field.isEnabled,
            textStyle = style,
            keyboardOptions = KeyboardOptions(keyboardType = keyboard),
            lineLimits =
                TextFieldLineLimits.MultiLine(
                    minHeightInLines = minLines,
                    maxHeightInLines = maxLines,
                ),
            cursorBrush =
                SolidColor(
                    if (prompt && field.getText().isEmpty()) Color.Transparent else Ink.prompt,
                ),
            decorator = decorator,
        )
    }
}

@Composable
private fun BlockCursor(blink: Boolean) {
    val alpha =
        if (blink && animationsOn()) {
            rememberInfiniteTransition(label = "cursor")
                .animateFloat(
                    1f,
                    0f,
                    infiniteRepeatable(tween(530, easing = LinearEasing), RepeatMode.Reverse),
                    label = "blink",
                )
        } else null
    Box(
        Modifier.padding(end = 4.dp, top = 1.dp)
            .size(9.dp, 18.dp)
            .graphicsLayer { this.alpha = alpha?.value ?: 1f }
            .background(Ink.prompt),
    )
}

@Composable
internal fun Rendered(control: Control) {
    DisposableEffect(control) {
        control.rendered()
        onDispose { control.disposed() }
    }
}

@Composable
private fun Page(title: String, onClose: () -> Unit, content: @Composable () -> Unit) {
    Column(
        Modifier.fillMaxSize()
            .background(Ink.background)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .imePadding(),
    ) {
        PageHeader(title, onClose)
        Column(
            Modifier.fillMaxWidth()
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 32.dp),
        ) {
            content()
        }
    }
}

@Composable
internal fun PageHeader(title: String, onClose: () -> Unit) {
    Row(
        Modifier.fillMaxWidth()
            .heightIn(min = 64.dp)
            .padding(horizontal = 6.dp)
            .padding(top = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconKey(Icon.BACK, Labels.CLOSE, onClick = onClose)
        BasicText(
            title,
            Modifier.weight(1f).semantics { heading() },
            style = Type.title.copy(color = Ink.bright),
        )
    }
}

@Composable
private fun ToolsPage(ui: UiState) {
    BackHandler { ui.toolsOpen = false }
    Page(title = "Project tools", onClose = { ui.toolsOpen = false }) {
        Heading("Model")
        ModelLine(ui, Modifier.offset(x = (-10).dp))
        Heading("App")
        BriefEntry(ui.projectBrief)
        projectTools(ui).forEach { ToolRow(it) }
        ui.screenshot?.let { bitmap ->
            Image(
                bitmap.asImageBitmap(),
                "selected screenshot",
                Modifier.fillMaxWidth().padding(top = 8.dp).clip(Corner.row),
            )
        }
        BasicText(
            "Selected screenshots stay on this phone for preview. They are not included in model requests.",
            Modifier.padding(top = 4.dp),
            style = Type.small.copy(color = Ink.dim),
        )
        Heading("Source")
        TerminalField(
            ui.source,
            Modifier.fillMaxWidth().padding(top = 8.dp),
            minLines = 8,
            maxLines = 24,
        )
        TerminalButton(
            ui.build,
            tone = Ink.bright,
            modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
        )
        val status = ui.status.getText().substringAfter('\n', "")
        if (status.isNotBlank()) BasicText(status, style = Type.small.copy(color = Ink.dim))
        Spacer(Modifier.height(24.dp))
        ToolRow(ui.deleteProject, tone = Ink.failed)
    }
}

internal fun projectTools(ui: UiState): List<Control> =
    listOf(
        ui.install,
        ui.undo,
        ui.previewContext,
        ui.exportApk,
        ui.exportSource,
        ui.selectScreenshot,
        ui.importCrashReport,
        ui.clearCrashReport,
    )

@Composable
internal fun ToolRow(control: Control, tone: Color = Ink.text) {
    Rendered(control)
    val color = if (control.isEnabled) tone else Ink.off
    Box(
        Modifier.fillMaxWidth()
            .clickable(enabled = control.isEnabled, role = Role.Button) { control.onClick.run() }
            .heightIn(min = 48.dp)
            .padding(vertical = 12.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        BasicText(control.label, style = Type.line.copy(color = color))
    }
}

@Composable
private fun SettingsPage(ui: UiState) {
    val close = {
        ui.providerKey.clear()
        ui.signInCode.clear()
        ui.serverKey.clear()
        ui.settingsOpen = false
    }
    DisposableEffect(Unit) {
        onDispose {
            ui.providerKey.clear()
            ui.signInCode.clear()
            ui.serverKey.clear()
            ui.keyResult = ""
            ui.serverResult = ""
            ui.onSettingsClosed.run()
        }
    }
    BackHandler(onBack = close)
    val howItWorks = remember { Control(Labels.HOW_IT_WORKS).apply { isEnabled = true } }
    howItWorks.onClick = Runnable {
        close()
        ui.onboarding = OnboardingStep.WELCOME
    }
    Page(title = "Settings", onClose = close) {
        Column {
            Heading("OpenRouter key")
            BasicText(
                "Your OpenRouter key lets this app use AI models. It is stored on this phone " +
                    "with Android Keystore and sent only to OpenRouter.",
                Modifier.padding(top = 4.dp),
                style = Type.body.copy(color = Ink.dim),
            )
            BasicText(
                "To cap what the key can spend, set a credit limit on it at openrouter.ai/keys.",
                Modifier.padding(top = 12.dp),
                style = Type.body.copy(color = Ink.dim),
            )
            BasicText(
                if (ui.hasKey) "A key is saved on this phone." else "No key is saved yet.",
                Modifier.padding(top = 12.dp),
                style = Type.body.copy(color = if (ui.hasKey) Ink.done else Ink.waiting),
            )
            OpenRouterSignIn(ui)
            TerminalField(
                ui.providerKey,
                Modifier.fillMaxWidth().padding(top = 16.dp),
                secret = true,
            )
            TerminalButton(
                ui.saveProviderKey,
                tone = Ink.bright,
                modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
            )
            if (ui.keyResult.isNotEmpty()) {
                BasicText(ui.keyResult, style = Type.small.copy(color = Ink.dim))
            }
            ToolRow(ui.removeProviderKey)

            ServerSection(ui)

            Heading("Limits for each run")
            BasicText(
                "A run goes on until it is done. You can stop it sooner. Nothing is limited " +
                    "unless you fill it in.",
                Modifier.padding(top = 4.dp),
                style = Type.body.copy(color = Ink.dim),
            )
            BasicText(
                "Most steps in a run",
                Modifier.padding(top = 16.dp, bottom = 6.dp),
                style = Type.body.copy(color = Ink.text),
            )
            TerminalField(ui.stepLimit, Modifier.fillMaxWidth(), keyboard = KeyboardType.Number)
            BasicText(
                "One step is one round of the builder thinking, then doing what it decided.",
                Modifier.padding(top = 6.dp),
                style = Type.small.copy(color = Ink.dim),
            )
            BasicText(
                "Most to spend in a run, in dollars",
                Modifier.padding(top = 16.dp, bottom = 6.dp),
                style = Type.body.copy(color = Ink.text),
            )
            TerminalField(ui.costLimit, Modifier.fillMaxWidth(), keyboard = KeyboardType.Decimal)
            TerminalButton(
                ui.saveLimits,
                tone = Ink.bright,
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
            )
            if (ui.limitsResult.isNotEmpty()) {
                BasicText(
                    ui.limitsResult,
                    Modifier.padding(top = 6.dp),
                    style = Type.small.copy(color = Ink.dim),
                )
            }
            SwitchRow(Labels.STOP_WHEN_STUCK, ui.stopWhenStuck) { ui.onToggleStopWhenStuck.run() }
            BasicText(
                "Ends a run when the same build error comes back after 3 fixes in a row.",
                style = Type.small.copy(color = Ink.dim),
            )
            SwitchRow(Labels.ASK_BEFORE_LIBRARIES, ui.askBeforeLibraries) {
                ui.onToggleAskBeforeLibraries.run()
            }
            BasicText(
                "The builder asks in the chat before it downloads a library.",
                style = Type.small.copy(color = Ink.dim),
            )
            SwitchRow(Labels.ASK_BEFORE_SKILLS, ui.askBeforeSkills) {
                ui.onToggleAskBeforeSkills.run()
            }
            BasicText(
                "The builder asks in the chat before it adds a skill you asked for.",
                style = Type.small.copy(color = Ink.dim),
            )

            BackupSection(ui)

            Heading("Notifications")
            BasicText(
                if (ui.notificationsAllowed) "Run notifications are on."
                else
                    "Run notifications are off. You will not see when a run is done or needs " +
                        "you while you are in another app.",
                Modifier.padding(top = 4.dp),
                style =
                    Type.body.copy(color = if (ui.notificationsAllowed) Ink.done else Ink.waiting),
            )
            if (!ui.notificationsAllowed) ToolRow(ui.openNotificationSettings, tone = Ink.prompt)

            SkillsSection(ui)

            Heading("About")
            ToolRow(howItWorks)
        }
    }
}

@Composable
private fun ServerSection(ui: UiState) {
    Heading("OpenAI-compatible server")
    BasicText(
        if (ui.hasServerKey) "A key is saved for " + ui.serverSaved + "."
        else "No server key is saved yet.",
        Modifier.padding(top = 4.dp),
        style = Type.body.copy(color = if (ui.hasServerKey) Ink.done else Ink.waiting),
    )
    TerminalField(
        ui.serverBase,
        Modifier.fillMaxWidth().padding(top = 16.dp),
        maxLines = 1,
        keyboard = KeyboardType.Uri,
    )
    TerminalField(ui.serverKey, Modifier.fillMaxWidth().padding(top = 8.dp), secret = true)
    TerminalButton(
        ui.saveServer,
        tone = Ink.bright,
        modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
    )
    if (ui.serverResult.isNotEmpty()) {
        BasicText(ui.serverResult, style = Type.small.copy(color = Ink.dim))
    }
    if (ui.hasServerKey) ToolRow(ui.removeServerKey)
}

@Composable
internal fun Heading(name: String) {
    BasicText(
        name,
        Modifier.padding(top = 28.dp).semantics { heading() },
        style = Type.strong.copy(color = Ink.bright),
    )
}

@Composable
private fun SwitchRow(label: String, on: Boolean, onToggle: () -> Unit) {
    Row(
        Modifier.fillMaxWidth()
            .toggleable(value = on, role = Role.Switch, onValueChange = { onToggle() })
            .heightIn(min = 48.dp)
            .padding(top = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicText(
            if (on) "[x]" else "[ ]",
            Modifier.padding(end = 12.dp),
            style = Type.line.copy(color = if (on) Ink.prompt else Ink.dim),
        )
        BasicText(label, style = Type.line.copy(color = Ink.text))
    }
}
