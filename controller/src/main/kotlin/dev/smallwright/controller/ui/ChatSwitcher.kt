package dev.smallwright.controller.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/**
 * Closes the chats, then runs [control] once. A second tap that lands before they are gone does
 * nothing, so a double tap on New chat makes one chat.
 */
internal fun runFromChats(ui: UiState, control: Control) {
    if (!ui.chatsOpen || !control.isEnabled) return
    ui.chatsOpen = false
    control.onClick.run()
}

/** Picks the chat at [position] once and closes the chats; later taps do nothing. */
internal fun pickChat(ui: UiState, position: Int): Boolean {
    if (!ui.chatsOpen || !ui.chatPicker.isEnabled) return false
    ui.chatsOpen = false
    ui.chatPicker.select(position)
    return true
}

/** The open app's chats, then New chat, under its title. A tap outside or Back closes them. */
@Composable
internal fun ChatSwitcher(ui: UiState) {
    val focus = LocalFocusManager.current
    val close = { ui.chatsOpen = false }
    LaunchedEffect(Unit) { focus.clearFocus() }
    BackHandler(onBack = close)
    BoxWithConstraints(Modifier.fillMaxSize()) {
        Box(
            Modifier.fillMaxSize()
                .pointerInput(Unit) { detectTapGestures { close() } }
                .semantics {
                    contentDescription = Labels.CLOSE_CHATS
                    onClick(Labels.CLOSE_CHATS) {
                        close()
                        true
                    }
                },
        )
        val chats = ui.chatPicker
        val list = rememberLazyListState((chats.selectedItemPosition - 2).coerceAtLeast(0))
        LazyColumn(
            Modifier.offset(42.dp, 68.dp)
                .width(minOf(270.dp, maxWidth - 58.dp))
                .heightIn(max = maxHeight * 0.6f)
                .shadow(24.dp, Corner.panel)
                .clip(Corner.panel)
                .background(Ink.panel),
            state = list,
            contentPadding = androidx.compose.foundation.layout.PaddingValues(6.dp),
        ) {
            itemsIndexed(chats.items) { position, title ->
                Chat(title, position == chats.selectedItemPosition, chats.isEnabled) {
                    pickChat(ui, position)
                }
            }
            item {
                Rendered(ui.newChat)
                Chat(ui.newChat.label, false, ui.newChat.isEnabled) {
                    runFromChats(ui, ui.newChat)
                }
            }
        }
    }
}

@Composable
private fun Chat(title: String, current: Boolean, enabled: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth()
            .clip(Corner.row)
            .then(if (current) Modifier.background(Ink.raised) else Modifier)
            .selectable(
                selected = current,
                enabled = enabled,
                role = Role.Button,
                onClick = onClick,
            )
            .heightIn(min = 48.dp)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PickedMark(current)
        BasicText(
            title,
            style =
                Type.line.copy(
                    color = if (!enabled) Ink.off else if (current) Ink.bright else Ink.text,
                ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** The prompt's mark beside the picked row; the others keep its room. Not read out. */
@Composable
internal fun PickedMark(picked: Boolean) {
    BasicText(
        if (picked) ">" else "",
        Modifier.width(10.dp).clearAndSetSemantics {},
        style = Type.line.copy(color = Ink.prompt),
    )
}
