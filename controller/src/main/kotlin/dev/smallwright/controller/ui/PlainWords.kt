package dev.smallwright.controller.ui

object PlainWords {
    private const val CODE_FILE =
        """[\w$./-]*[\w$-]+\.(?:java|kt|xml|json|txt|jar|aar|class|dex|gradle|pro|pom)\b"""
    private val CODE =
        Regex(
            """$CODE_FILE|\bline \d+|\b\w+(?:\.\w+){2,}|\b\w+/\w+|\w\(|\b[A-Za-z]+_\w+|[{};<>=]""",
        )
    private val FENCED = Regex("""(?m)^[ \t]*```[\s\S]*?(?:^[ \t]*```[ \t]*$|\z)""")
    private val CODE_LINE =
        Regex(
            """(?m)^[ \t]*(?:(?:import|package|public|private|protected|return)\b.*[;{]|@\w+.*|""" +
                """</?\w.*>|[{}()\];]+|//.*|.*[;{}])[ \t]*$\n?""",
        )
    private val QUOTED = Regex("""`[^`\n]+`""")
    private val FILE = Regex("""$CODE_FILE(?::\d+)*""")
    private val GAPS = Regex("""\n{3,}""")
    private const val HIDDEN = "(The code is not shown here.)"

    @JvmStatic fun hasCode(text: String): Boolean = CODE.containsMatchIn(text)

    @JvmStatic
    fun reply(text: String): String {
        if ("```" !in text) return text
        val words = FENCED.replace(text, "").replace(GAPS, "\n\n").trim()
        return words.ifEmpty { HIDDEN }
    }

    @JvmStatic
    fun thinking(text: String): String =
        FENCED.replace(text, "")
            .replace(CODE_LINE, "")
            .replace(QUOTED) { if (hasCode(it.value)) "some code" else it.value.trim('`') }
            .replace(FILE, "a file")
            .replace(GAPS, "\n\n")
            .trim()
}
