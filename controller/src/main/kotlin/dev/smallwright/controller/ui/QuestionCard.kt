package dev.smallwright.controller.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.smallwright.agent.QuestionRound
import dev.smallwright.project.ChatStore

private const val SOMETHING_ELSE = "Something else"
private const val SEND_ANSWERS = "Send answers"

/**
 * The person's picks for one round: the recommended answer of each question until they pick
 * another, or the words they type for something else.
 */
class RoundAnswers(val round: QuestionRound) {
    private val picks = mutableStateListOf<Int>().apply { repeat(round.questions.size) { add(0) } }
    val own: List<TextBox> = List(round.questions.size) { TextBox(hint = "Your answer") }

    fun picked(question: Int): Int = picks[question]

    /** Picks a choice; the index just past the last choice is something else. */
    fun pick(question: Int, choice: Int) {
        picks[question] = choice
    }

    fun typing(question: Int): Boolean = picks[question] == round.questions[question].choices.size

    val complete: Boolean
        get() = round.questions.indices.all { !typing(it) || own[it].getText().isNotBlank() }

    /** The answers, then the person's own words from [prompt]. */
    fun message(prompt: String): String {
        val given =
            round.questions.indices.map {
                if (typing(it)) own[it].getText() else round.questions[it].choices[picks[it]]
            }
        return round.answers(given, prompt)
    }
}

/**
 * Sends the answers with the person's words after them, leaving the prompt as they typed it: a
 * refused Send can be tried again without the answers ever being in the prompt twice.
 */
internal fun sendAnswers(ui: UiState, answers: RoundAnswers) {
    ui.sendAnswers(answers.message(ui.modelRequest.getText()))
}

/** The index of the round still waiting for answers: the latest, when nothing was sent after it. */
fun openRound(turns: List<Turn>, live: Boolean): Int {
    if (live) return -1
    val asked = turns.indexOfLast { it.role == ChatStore.QUESTION }
    return if (asked > turns.indexOfLast { it.role == "user" }) asked else -1
}

/** A round from the builder: answerable while [open], plain text once answered. */
@Composable
internal fun QuestionTurn(ui: UiState, saved: String, open: Boolean) {
    val round = remember(saved) { QuestionRound.fromSaved(saved) }
    Column(verticalArrangement = Arrangement.spacedBy(20.dp)) {
        if (round.intro.isNotEmpty()) BuilderReply(round.intro)
        if (open) QuestionCard(ui, remember(round) { RoundAnswers(round) })
        else AnsweredRound(round)
    }
}

@Composable
private fun QuestionCard(ui: UiState, answers: RoundAnswers) {
    val idle = ui.modelRequest.isEnabled
    Column(verticalArrangement = Arrangement.spacedBy(20.dp)) {
        answers.round.questions.forEachIndexed { number, question ->
            Column(Modifier.fillMaxWidth().selectableGroup()) {
                QuestionText(question.text)
                question.choices.forEachIndexed { choice, text ->
                    Choice(
                        text,
                        if (choice == 0) recommended(question.reason) else "",
                        answers.picked(number) == choice,
                        idle,
                    ) {
                        answers.pick(number, choice)
                    }
                }
                Choice(SOMETHING_ELSE, "", answers.typing(number), idle) {
                    answers.pick(number, question.choices.size)
                }
                if (answers.typing(number)) {
                    val own = answers.own[number]
                    LaunchedEffect(idle) { own.isEnabled = idle }
                    TerminalField(own, Modifier.fillMaxWidth().padding(top = 8.dp))
                }
            }
        }
        SendAnswers(ui.generate.isEnabled && answers.complete) { sendAnswers(ui, answers) }
    }
}

private fun recommended(reason: String) =
    if (reason.isEmpty()) "Recommended" else "Recommended: $reason"

@Composable
private fun AnsweredRound(round: QuestionRound) {
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        for (question in round.questions) {
            Column {
                QuestionText(question.text)
                BasicText(
                    question.choices.first() +
                        " (recommended)" +
                        question.choices.drop(1).joinToString("") { ", $it" },
                    style = Type.small.copy(color = Ink.dim),
                )
            }
        }
    }
}

@Composable
private fun QuestionText(text: String) {
    BasicText(
        text,
        Modifier.padding(bottom = 8.dp).semantics { heading() },
        style = Type.strong.copy(color = Ink.bright),
    )
}

/** One answer to tap, with the prompt's mark before it while picked. */
@Composable
private fun Choice(
    text: String,
    note: String,
    picked: Boolean,
    enabled: Boolean,
    onPick: () -> Unit,
) {
    val tone = if (picked) Ink.prompt else Ink.text
    Row(
        Modifier.fillMaxWidth()
            .clip(Corner.row)
            .then(if (picked) Modifier.background(Ink.panel) else Modifier)
            .selectable(picked, enabled = enabled, role = Role.RadioButton, onClick = onPick)
            .heightIn(min = 48.dp)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        PickedMark(picked)
        Column {
            BasicText(
                text,
                style =
                    Type.line.copy(
                        color = if (enabled) tone else Ink.dim,
                        fontWeight = if (picked) FontWeight.SemiBold else FontWeight.Normal,
                    ),
            )
            if (note.isNotEmpty()) BasicText(note, style = Type.small.copy(color = Ink.dim))
        }
    }
}

@Composable
private fun SendAnswers(enabled: Boolean, onSend: () -> Unit) {
    val send = remember { Control(SEND_ANSWERS) }
    send.isEnabled = enabled
    send.onClick = Runnable(onSend)
    TerminalButton(send, tone = Ink.prompt)
}
