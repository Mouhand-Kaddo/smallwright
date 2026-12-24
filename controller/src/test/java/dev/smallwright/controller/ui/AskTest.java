package dev.smallwright.controller.ui;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;

import java.util.ArrayList;
import java.util.List;
import org.junit.Test;

public final class AskTest {
    private final UiState ui = new UiState();
    private final List<String> events = new ArrayList<>();

    @Test
    public void acceptingRunsTheActionOnce() {
        ui.ask(question("Delete"));
        ui.acceptAsk();
        ui.acceptAsk();
        ui.dismissAsk();
        assertEquals(List.of("Delete"), events);
        assertNull(ui.getAsked());
    }

    @Test
    public void dismissingOnlyCancels() {
        ui.ask(question("Restore"));
        ui.dismissAsk();
        ui.acceptAsk();
        assertEquals(List.of("not Restore"), events);
    }

    @Test
    public void aSecondQuestionCancelsTheFirst() {
        ui.ask(question("Restore"));
        ui.ask(question("Delete"));
        assertEquals(List.of("not Restore"), events);
        assertEquals("Delete", ui.getAsked().getTitle());
    }

    @Test
    public void aRefusedPhraseKeepsTheQuestionOpenAndAnAcceptedOneIsForgotten() {
        Phrase phrase = new Phrase("Backup phrase");
        Ask ask =
                Ask.phrases(
                        "Restore a backup",
                        "",
                        "Open",
                        List.of(phrase),
                        () -> {
                            if (phrase.getField().getText().length() > 4) return true;
                            phrase.setProblem("Too short");
                            return false;
                        });
        ui.ask(ask);
        phrase.getField().setText("abc");
        ui.acceptAsk();
        assertSame(ask, ui.getAsked());
        assertEquals("Too short", phrase.getProblem());
        assertEquals("abc", phrase.getField().getText());

        phrase.getField().setText("abcdef");
        ui.acceptAsk();
        assertNull(ui.getAsked());
        assertEquals("", phrase.getProblem());
        assertEquals("", phrase.getField().getText());
    }

    @Test
    public void aDismissedPhraseIsForgotten() {
        Phrase phrase = new Phrase("Backup phrase");
        ui.ask(Ask.phrases("Restore a backup", "", "Open", List.of(phrase), () -> true));
        phrase.getField().setText("abcdef");
        ui.dismissAsk();
        assertEquals("", phrase.getField().getText());
    }

    private Ask question(String title) {
        return new Ask(title, "", title, () -> events.add(title))
                .otherwise(() -> events.add("not " + title));
    }
}
