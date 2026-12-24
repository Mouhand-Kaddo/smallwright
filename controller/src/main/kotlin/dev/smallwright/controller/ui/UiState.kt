package dev.smallwright.controller.ui

import android.graphics.Bitmap
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.referentialEqualityPolicy
import androidx.compose.runtime.setValue
import dev.smallwright.agent.ModelChoice
import dev.smallwright.agent.ReasoningLevel
import java.util.function.Consumer

class TextBox(initial: String = "", hint: String = "") {
    val state = TextFieldState(initial)
    var hint by mutableStateOf(hint)
    var isEnabled by mutableStateOf(true)

    fun getText(): String = state.text.toString()

    fun setText(text: CharSequence) = state.setTextAndPlaceCursorAtEnd(text.toString())

    fun chars(): CharSequence = state.text

    @OptIn(ExperimentalFoundationApi::class)
    fun clear() {
        state.clearText()
        state.undoState.clearHistory()
    }
}

class Control(label: String) {
    var label by mutableStateOf(label)
    var isEnabled by mutableStateOf(false)
    private var shownCount by mutableIntStateOf(0)
    val isShown: Boolean
        get() = shownCount > 0

    var onClick: Runnable = Runnable {}

    fun getText(): String = label

    fun setText(text: String) {
        label = text
    }

    fun setOnClickListener(listener: Runnable) {
        onClick = listener
    }

    fun rendered() {
        shownCount++
    }

    fun disposed() {
        shownCount--
    }
}

class Picker {
    var items by mutableStateOf(listOf<String>())
    var selectedItemPosition by mutableStateOf(-1)
    var isEnabled by mutableStateOf(true)
    var onSelect: (Int) -> Unit = {}

    fun getCount(): Int = items.size

    fun setSelection(position: Int) {
        selectedItemPosition = position
    }

    fun select(position: Int) {
        if (position < 0 || position >= items.size) return
        selectedItemPosition = position
        onSelect(position)
    }
}

data class Turn
@JvmOverloads
constructor(
    val role: String,
    val revision: Int,
    val text: String,
    val images: List<Bitmap> = emptyList(),
)

data class Step
@JvmOverloads
constructor(
    val kind: StepKind,
    val text: String,
    val detail: String = "",
    val trace: String = "",
    val picture: ByteArray? = null,
)

enum class StepKind {
    THINKING,
    RUNNING,
    ASKING,
    CALLED,
    SAID,
    DONE,
    FAILED,
    PLAN,
}

data class LiveRun(val chatId: String, val request: String?, val steps: List<Step>)

object StepLog {
    @JvmStatic
    fun encode(steps: List<Step>): String =
        steps.joinToString("\n") { step ->
            val kind =
                when (step.kind) {
                    StepKind.THINKING,
                    StepKind.RUNNING,
                    StepKind.ASKING -> StepKind.FAILED
                    else -> step.kind
                }
            val fields = listOf(kind.name.lowercase(), clean(step.text), clean(step.detail))
            (if (step.trace.isEmpty()) fields else fields + escaped(step.trace)).joinToString("\t")
        }

    @JvmStatic
    fun decode(text: String): List<Step> =
        text
            .lines()
            .filter { it.isNotBlank() }
            .map { line ->
                val parts = line.split('\t', limit = 4)
                val kind = StepKind.entries.firstOrNull { it.name.lowercase() == parts[0] }
                if (kind == null || parts.size < 2) Step(StepKind.DONE, line.trim())
                else
                    Step(
                        kind,
                        parts[1],
                        parts.getOrElse(2) { "" },
                        unescaped(parts.getOrElse(3) { "" }),
                    )
            }

    private fun clean(text: String) = text.replace(Regex("[\\t\\r\\n]+"), " ").trim()

    private fun escaped(text: String) =
        text.replace("\r", "").replace("\\", "\\\\").replace("\n", "\\n").replace("\t", "\\t")

    private fun unescaped(text: String) = buildString {
        var index = 0
        while (index < text.length) {
            val char = text[index++]
            if (char != '\\' || index == text.length) {
                append(char)
                continue
            }
            when (val next = text[index++]) {
                'n' -> append('\n')
                't' -> append('\t')
                else -> append(next)
            }
        }
    }
}

data class AppRow(
    val id: String,
    val name: String,
    val chat: String,
    val state: AppRowState,
    val changedAt: Long,
    val icon: Bitmap? = null,
)

enum class AppRowState {
    WORKING,
    INSTALL,
    INSTALLED,
    IDLE,
}

data class SkillRow(
    val name: String,
    val description: String,
    val on: Boolean,
    val replaces: Boolean = false,
    val personOnly: Boolean = false,
    val onlyIn: String? = null,
)

enum class OnboardingStep {
    WELCOME,
    KEY,
    MODEL,
    PLATFORM,
}

enum class PlatformState {
    OFFER,
    DOWNLOADING,
    FAILED,
    DONE,
}

enum class WorkerState {
    READY,
    MISSING,
    OUTDATED,
    OTHER_KEY,
}

enum class ModelListState {
    IDLE,
    LOADING,
    LOADED,
    FAILED,
}

class UiState {
    val status = TextBox("Smallwright\nConnecting to isolated compiler worker...")
    val source = TextBox(hint = "The app's main source file")
    val modelRequest = TextBox(hint = "Message")
    val providerKey = TextBox(hint = "sk-or-...")
    val signInCode = TextBox(hint = "Code from OpenRouter")
    val serverBase = TextBox(hint = "https://api.example.com/v1")
    val serverKey = TextBox(hint = "API key")
    val serverModel = TextBox(hint = "Model name")
    val modelSearch = TextBox(hint = "Search models")
    val testHandoff = TextBox("Build an app to begin testing.")
    val chatHistory = TextBox("Start a chat to work on this project.")
    val stepLimit = TextBox(hint = "No limit")
    val costLimit = TextBox(hint = "No limit")
    val skillLink = TextBox(hint = "GitHub link")

    val stop = Control(Labels.STOP)
    val newProject = Control(Labels.NEW_PROJECT)
    val newChat = Control(Labels.NEW_CHAT)
    val generate = Control(Labels.GENERATE)
    val install = Control(Labels.INSTALL)
    val acceptTest = Control(Labels.ACCEPT)
    val openApp = Control(Labels.OPEN_APP)
    val build = Control(Labels.BUILD_SOURCE)
    val undo = Control(Labels.UNDO)
    val previewContext = Control(Labels.PREVIEW_CONTEXT)
    val exportApk = Control(Labels.EXPORT_APK)
    val exportSource = Control(Labels.EXPORT_SOURCE)
    val selectScreenshot = Control(Labels.SELECT_SCREENSHOT)
    val attachImages = Control(Labels.ATTACH_IMAGES)
    val importCrashReport = Control(Labels.IMPORT_CRASH)
    val clearCrashReport = Control(Labels.CLEAR_CRASH)
    val deleteProject = Control(Labels.DELETE_PROJECT)
    val signIn = Control(Labels.SIGN_IN)
    val useSignInCode = Control(Labels.USE_CODE)
    val saveProviderKey = Control(Labels.SAVE_KEY)
    val removeProviderKey = Control(Labels.REMOVE_KEY)
    val saveServer = Control(Labels.SAVE_SERVER)
    val removeServerKey = Control(Labels.REMOVE_SERVER_KEY)
    val useServerModel = Control(Labels.USE_MODEL)
    val saveLimits = Control(Labels.SAVE_LIMITS)
    val addLibrary = Control(Labels.ADD_LIBRARY)
    val skipLibrary = Control(Labels.SKIP_LIBRARY)
    val openNotificationSettings = Control(Labels.OPEN_NOTIFICATION_SETTINGS)
    val backUp = Control(Labels.BACK_UP)
    val restoreBackup = Control(Labels.RESTORE_BACKUP)
    val findSkills = Control(Labels.FIND_SKILLS)
    val addSkills = Control("")
    val replaceSkills = Control(Labels.REPLACE_SKILLS)
    val cancelSkills = Control(Labels.CANCEL_SKILLS)
    val removeAllSkills = Control(Labels.REMOVE_ALL_SKILLS)

    val projectPicker = Picker()
    val chatPicker = Picker()

    var transcript by mutableStateOf(listOf<Turn>())
    var selectedChatId by mutableStateOf<String?>(null)
    var undoUnder by mutableIntStateOf(-1)
    var live by mutableStateOf<LiveRun?>(null)
    var waitingNotes by mutableStateOf(listOf<String>())
    var screenshot by mutableStateOf<Bitmap?>(null)
    var attachments by mutableStateOf(listOf<Bitmap>())
    var sending by mutableStateOf(listOf<Bitmap>())
    var keyResult by mutableStateOf("")
    var hasKey by mutableStateOf(false)
    var signInStarted by mutableStateOf(false)
    var serverSaved by mutableStateOf("")
    var hasServerKey by mutableStateOf(false)
    var serverResult by mutableStateOf("")
    var limitsResult by mutableStateOf("")
    var stopWhenStuck by mutableStateOf(false)
    var askBeforeLibraries by mutableStateOf(false)
    var askBeforeSkills by mutableStateOf(false)
    var notificationsAllowed by mutableStateOf(true)
    var foundSkills by mutableStateOf(listOf<SkillRow>())
    var skillsReplacing by mutableStateOf(listOf<String>())
    var skills by mutableStateOf(listOf<SkillRow>())
    var skillsMessage by mutableStateOf("")
    var skillsDamaged by mutableStateOf(false)
    var appsOpen by mutableStateOf(false)
    var apps by mutableStateOf(listOf<AppRow>())
    var onReadApps: Runnable = Runnable {}
    var chatsOpen by mutableStateOf(false)
    var sendAnswers: (String) -> Unit = {}
    var openingProject by mutableStateOf(false)
    var toolsOpen by mutableStateOf(false)
    var projectBrief by mutableStateOf("")
    var settingsOpen by mutableStateOf(false)
    var modelPageOpen by mutableStateOf(false)
    var onboarding by mutableStateOf<OnboardingStep?>(null)
    var onboardingDone by mutableStateOf(false)
    var platform by mutableStateOf(PlatformState.OFFER)
    var platformBytes by mutableLongStateOf(0L)
    var platformTotal by mutableLongStateOf(1L)
    var platformMessage by mutableStateOf("")
    var platformNeededNote by mutableStateOf(false)
    var worker by mutableStateOf(WorkerState.READY)
    var fix by mutableStateOf<Fix?>(null)

    var model by mutableStateOf(ModelChoice.DEFAULT, referentialEqualityPolicy())
    var models by mutableStateOf(listOf<ModelChoice>())
    var modelList by mutableStateOf(ModelListState.IDLE)
    var onLoadModels: Runnable = Runnable {}
    var serverModels by mutableStateOf(listOf<ModelChoice>())
    var serverModelList by mutableStateOf(ModelListState.IDLE)
    var onLoadServerModels: Runnable = Runnable {}
    var onPickModel: Consumer<ModelChoice> = Consumer {}
    var reasoning by mutableStateOf(ReasoningLevel.DEFAULT)
    var onPickReasoning: Consumer<ReasoningLevel> = Consumer {}
    var onFinishOnboarding: Runnable = Runnable {}
    var onGetPlatform: Runnable = Runnable {}
    var onInstallWorker: Runnable = Runnable {}
    var onFix: Consumer<Fix> = Consumer {}
    var onToggleStopWhenStuck: Runnable = Runnable {}
    var onToggleAskBeforeLibraries: Runnable = Runnable {}
    var onToggleAskBeforeSkills: Runnable = Runnable {}
    var onShowSkills: Runnable = Runnable {}
    var backupLast by mutableStateOf("")
    var backupResult by mutableStateOf("")
    var onShowBackup: Runnable = Runnable {}
    var onSettingsClosed: Runnable = Runnable {}
    var onToggleFoundSkill: Consumer<String> = Consumer {}
    var onToggleSkill: Consumer<String> = Consumer {}
    var onRemoveSkill: Consumer<String> = Consumer {}
    var onRemoveAttachment: Consumer<Int> = Consumer {}

    var asked by mutableStateOf<Ask?>(null)
        private set

    fun ask(ask: Ask) {
        dismissAsk()
        asked = ask
    }

    fun acceptAsk() {
        val ask = asked ?: return
        if (!ask.accept()) return
        ask.forget()
        if (asked === ask) asked = null
    }

    fun dismissAsk() {
        val ask = asked ?: return
        asked = null
        ask.forget()
        ask.dismiss()
    }

    init {
        newProject.isEnabled = true
        newChat.isEnabled = true
        previewContext.isEnabled = true
        selectScreenshot.isEnabled = true
        importCrashReport.isEnabled = true
        clearCrashReport.isEnabled = true
        signIn.isEnabled = true
        useSignInCode.isEnabled = true
        saveProviderKey.isEnabled = true
        removeProviderKey.isEnabled = true
        saveServer.isEnabled = true
        removeServerKey.isEnabled = true
        useServerModel.isEnabled = true
        saveLimits.isEnabled = true
        addLibrary.isEnabled = true
        skipLibrary.isEnabled = true
        openNotificationSettings.isEnabled = true
        findSkills.isEnabled = true
        replaceSkills.isEnabled = true
        cancelSkills.isEnabled = true
        removeAllSkills.isEnabled = true
    }
}
