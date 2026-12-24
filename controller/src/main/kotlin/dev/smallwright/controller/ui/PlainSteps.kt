package dev.smallwright.controller.ui

object PlainSteps {
    private class Rule(val starts: List<String>, val one: String, val many: String = one)

    private val DONE =
        listOf(
            Rule(listOf("Read "), "Read a file", "Read %d files"),
            Rule(listOf("Created ", "Wrote ", "Edited "), "Changed a file", "Changed %d files"),
            Rule(listOf("Deleted "), "Deleted a file", "Deleted %d files"),
            Rule(listOf("Listed the project's files"), "Looked through the app"),
            Rule(listOf("Searched for "), "Searched the app", "Searched the app %d times"),
            Rule(listOf("Looked up "), "Looked something up", "Looked up %d things"),
        )

    private val FAILED =
        listOf(
            Rule(listOf("Could not read "), "Could not read a file"),
            Rule(
                listOf("Could not write ", "Could not edit ", "Could not delete "),
                "Could not change a file",
            ),
            Rule(listOf("Could not look up "), "Could not look something up"),
            Rule(
                listOf("The builder used a tool the wrong way"),
                "The builder tried something that did not work",
            ),
            Rule(listOf("The manifest was refused"), "The build failed"),
            Rule(listOf("Could not save the changes"), "Could not save the changes"),
        )

    private val WORDS =
        setOf(
            "Read the build errors",
            "Read the crash report",
            "Wrote the project brief",
            "Could not read a crash report",
        )
    private val LIBRARY = Regex("""[A-Za-z][\w.-]*:([A-Za-z][\w.-]*)""")

    @JvmStatic
    fun of(steps: List<Step>): List<Step> {
        val shown = mutableListOf<Step>()
        var last: Rule? = null
        var repeats = 0
        for (step in steps) {
            val rule = rule(step)
            val plain = of(step)
            if (rule != null && rule === last && plain.trace.isEmpty()) {
                repeats++
                shown[shown.lastIndex] = plain.copy(text = rule.many.format(repeats))
            } else {
                shown += plain
                repeats = 1
            }
            last = rule
        }
        return shown
    }

    @JvmStatic
    fun of(step: Step): Step {
        if (step.kind == StepKind.SAID || step.kind == StepKind.PLAN) return step
        val trace = if (step.trace.isEmpty()) "" else PlainWords.thinking(step.trace)
        val rule = rule(step)
        if (rule != null) return step.copy(text = rule.one, detail = "", trace = trace)
        if (step.kind == StepKind.ASKING) return step
        val text =
            if (step.text.startsWith("Read skill ")) step.text.substringBefore(", ")
            else if ("library " in step.text.lowercase()) withoutGroups(step.text) else step.text
        val detail =
            if (
                step.kind == StepKind.FAILED &&
                    (aboutTheApp(step) && PlainWords.hasCode(step.detail) ||
                        aboutAScreen(step) && "activity" in step.detail.lowercase())
            )
                ""
            else if (text.startsWith("Added library ") || text.startsWith("Changed library "))
                withoutGroups(step.detail)
            else step.detail
        return step.copy(text = text, detail = detail, trace = trace)
    }

    private fun aboutTheApp(step: Step) =
        "build" in step.text.lowercase() ||
            "library" in step.text ||
            "libraries" in step.text ||
            step.text == "The app was not installed" ||
            aboutAScreen(step)

    private fun aboutAScreen(step: Step) = step.text == "Could not look at the app"

    private fun withoutGroups(text: String) = LIBRARY.replace(text, "$1")

    private fun rule(step: Step): Rule? {
        val text = step.text
        if (text in WORDS || " skill " in text || "https://" in step.detail) return null
        val rules =
            when (step.kind) {
                StepKind.DONE -> DONE
                StepKind.FAILED -> FAILED
                else -> return null
            }
        return rules.firstOrNull { rule -> rule.starts.any { text.startsWith(it) } }
    }
}
