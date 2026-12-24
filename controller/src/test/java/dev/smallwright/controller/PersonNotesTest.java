package dev.smallwright.controller;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;
import org.junit.Test;

public final class PersonNotesTest {
    private final List<List<String>> shown = new ArrayList<>();
    private final PersonNotes notes = new PersonNotes(shown::add);

    @Test
    public void handsOverWhatIsWaitingOnceAndInOrder() {
        assertTrue(notes.add(" one "));
        assertTrue(notes.add("two"));
        assertEquals(List.of("one", "two"), notes.take());
        assertEquals(List.of(), notes.take());
        assertEquals(List.of(List.of("one"), List.of("one", "two"), List.of()), shown);
    }

    @Test
    public void closesOnlyWhenNothingIsWaiting() {
        notes.add("wait");
        assertEquals(List.of("wait"), notes.takeOrClose());
        assertTrue(notes.isOpen());
        assertEquals(List.of(), notes.takeOrClose());
        assertFalse(notes.isOpen());
        assertFalse(notes.add("late"));
    }

    @Test
    public void closingGivesBackWhatWasNeverRead() {
        notes.add("unread");
        assertEquals(List.of("unread"), notes.close());
        assertFalse(notes.isOpen());
    }

    @Test
    public void refusesEmptyOversizedAndTooManyMessages() {
        assertFalse(notes.add(" \n"));
        assertFalse(notes.add("x".repeat(PersonNotes.MAX_BYTES + 1)));
        for (int index = 0; index < PersonNotes.MAX_WAITING; index++)
            assertTrue(notes.add("note " + index));
        assertFalse(notes.add("one more"));
        notes.take();
        String large = "x".repeat(PersonNotes.MAX_BYTES);
        int added = 0;
        while (notes.add(large)) {
            notes.take();
            added++;
        }
        assertEquals(PersonNotes.MAX_RUN_BYTES / PersonNotes.MAX_BYTES - 1, added);
    }
}
