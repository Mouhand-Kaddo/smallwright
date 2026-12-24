package dev.smallwright.controller.ui;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;
import org.junit.Test;

public final class PlainStepsTest {
    private static Step step(StepKind kind, String text, String detail, String trace) {
        return new Step(kind, text, detail, trace);
    }

    private static Step done(String text) {
        return step(StepKind.DONE, text, "", "");
    }

    private static List<String> texts(Step... steps) {
        List<String> texts = new ArrayList<>();
        for (Step shown : PlainSteps.of(List.of(steps))) texts.add(shown.getText());
        return texts;
    }

    @Test
    public void filesAreCountedWithoutTheirNames() {
        assertEquals(
                List.of(
                        "Looked through the app",
                        "Read 2 files",
                        "Searched the app",
                        "Changed 3 files",
                        "Deleted a file",
                        "Read a file",
                        "Looked something up"),
                texts(
                        done("Listed the project's files"),
                        done("Read MainActivity.java"),
                        done("Read res/layout/main.xml"),
                        done("Searched for \"setText(\""),
                        done("Created Glass.java"),
                        done("Edited MainActivity.java"),
                        done("Wrote AndroidManifest.xml"),
                        done("Deleted Old.java"),
                        done("Read Glass.java"),
                        done("Looked up RecyclerView.Adapter")));
    }

    @Test
    public void stepsInPlainWordsStayAsTheyAre() {
        for (String text :
                List.of(
                        "Read the build errors",
                        "Read the crash report",
                        "Wrote the project brief",
                        "Read skill tdd",
                        "Built on this phone in 9.1 s",
                        "Looked at the app",
                        "Made an app icon")) assertEquals(List.of(text), texts(done(text)));
        Step page =
                step(
                        StepKind.DONE,
                        "Read developer.android.com/guide",
                        "https://developer.android.com/guide",
                        "");
        assertEquals(page, PlainSteps.of(page));
    }

    @Test
    public void failuresKeepNoCode() {
        Step edit =
                PlainSteps.of(
                        step(
                                StepKind.FAILED,
                                "Could not edit MainActivity.java",
                                "old_text is not in java/a/MainActivity.java",
                                ""));
        assertEquals("Could not change a file", edit.getText());
        assertEquals("", edit.getDetail());
        Step manifest =
                PlainSteps.of(
                        step(StepKind.FAILED, "The manifest was refused", "names .Missing", ""));
        assertEquals("The build failed", manifest.getText());
        assertEquals("", manifest.getDetail());
        String mistake = "The app's code has a mistake in Main.java line 1: undefined method.";
        assertEquals(
                "",
                PlainSteps.of(step(StepKind.FAILED, "The build failed", mistake, "")).getDetail());
        assertEquals(
                "3 errors",
                PlainSteps.of(step(StepKind.FAILED, "The build failed", "3 errors", ""))
                        .getDetail());
    }

    @Test
    public void aFailedLookOrInstallNamesNoScreenOrTool() {
        for (String detail :
                List.of(
                        "The app does not have that activity.",
                        "The app may have crashed, and read_crash_report has the report."))
            assertEquals(
                    "",
                    PlainSteps.of(step(StepKind.FAILED, "Could not look at the app", detail, ""))
                            .getDetail());
        String cancelled = "The install was cancelled in Android's prompt.";
        assertEquals(
                cancelled,
                PlainSteps.of(step(StepKind.FAILED, "The app was not installed", cancelled, ""))
                        .getDetail());
    }

    @Test
    public void librariesAreShownByTheirShortName() {
        Step added =
                PlainSteps.of(
                        step(
                                StepKind.DONE,
                                "Added library com.google.android.material:material 1.13.0",
                                "Also androidx.core:core 1.16.0",
                                ""));
        assertEquals("Added library material 1.13.0", added.getText());
        assertEquals("Also core 1.16.0", added.getDetail());
    }

    @Test
    public void thinkingKeepsTheWordsAndDropsTheCode() {
        String thinking =
                PlainWords.thinking(
                        "I'll make the glasses bigger.\n"
                                + "import android.view.View;\n"
                                + "        button.setText(\"Add\");\n"
                                + "    }\n"
                                + "<TextView android:id=\"@+id/a\">\n"
                                + "```java\nint a = 1\n```\n"
                                + "Then I edit `res/layout/main.xml` and MainActivity.java:41.");
        assertEquals(
                "I'll make the glasses bigger.\nThen I edit some code and a file.",
                thinking.replaceAll("\\n+", "\n"));
        assertEquals("Now", PlainWords.thinking("Now\n```java\nint a = 1"));
    }

    @Test
    public void aReplyDropsCodeBlocksOnly() {
        assertEquals("Done. Tap 3 + 1.", PlainWords.reply("Done. Tap 3 + 1."));
        assertEquals(
                "Here it is:\n\nAnything else?",
                PlainWords.reply("Here it is:\n\n```java\nint a = 1;\n```\n\nAnything else?"));
        assertEquals("(The code is not shown here.)", PlainWords.reply("```\nint a;\n```"));
    }

    @Test
    public void codeIsToldFromPlainWords() {
        for (String code :
                List.of("Main.java", "on line 12", "res/values", "a.b.C is missing", "call(1)"))
            assertTrue(code, PlainWords.hasCode(code));
        for (String words : List.of("3 errors", "The app is 40 MB, more than 32.", "Not found."))
            assertFalse(words, PlainWords.hasCode(words));
    }
}
