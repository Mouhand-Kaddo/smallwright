package dev.smallwright.controller;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public final class TextEditTest {
    private static String edited(String text, String oldText, String newText) throws Exception {
        return TextEdit.apply("a.txt", text, oldText, newText, false).text;
    }

    private static String refused(String text, String oldText, String newText) {
        return assertThrows(TextEdit.Refused.class, () -> edited(text, oldText, newText))
                .getMessage();
    }

    @Test
    public void replacesTheExactTextFirst() throws Exception {
        assertEquals("one 2 three", edited("one two three", "two", "2"));
        assertEquals("a\nb\n", edited("a\nx  \nb\n", "x  \n", ""));
        assertEquals("$1\\", edited("x", "x", "$1\\"));
    }

    @Test
    public void forgivesTrailingSpacesLineEndingsAndTypographicMarks() throws Exception {
        assertEquals("a\nB\nc\n", edited("a\nb  \nc\n", "a\nb\n", "a\nB\n"));
        assertEquals("a\r\nB\r\nc\r\n", edited("a\r\nb\r\nc\r\n", "a\nb\n", "a\nB\n"));
        assertEquals(
                "x\n", edited("say \u201chi\u201d \u2013 it\u2019s\n", "say \"hi\" - it's", "x"));
        assertEquals("x", edited("a\u00a0b", "a b", "x"));
    }

    @Test
    public void neverForgivesIndentationOrPartOfALine() {
        assertTrue(refused("    run();\n", "\trun();\n", "x").contains("does not occur"));
        assertTrue(refused("say \u201chi\u201d now\n", "\"hi\"", "x").contains("does not occur"));
    }

    @Test
    public void refusesSeveralPlacesUnlessAskedForAll() throws Exception {
        String text = "a\nb\na\n";
        String why = refused(text, "a", "c");
        assertTrue(why, why.contains("at lines 1, 3."));
        assertTrue(refused("aaa", "aa", "b").contains("more than once"));
        TextEdit all = TextEdit.apply("a.txt", text, "a", "c", true);
        assertEquals("c\nb\nc\n", all.text);
        assertEquals(2, all.replaced);
        assertEquals("ba", TextEdit.apply("a.txt", "aaa", "aa", "b", true).text);
    }

    @Test
    public void showsTheClosestTextWhenNothingMatches() {
        String why = refused("one\n  two();\n  three(1);\n", "two();\nthree(2);\n", "x");
        assertTrue(why, why.contains("line 2"));
        assertTrue(why, why.contains("  two();\n  three(1);\n"));
        String nothing = refused("one\n", "zebra", "x");
        assertTrue(nothing, nothing.contains("Read the file again"));
        assertFalse(nothing, nothing.contains("closest"));
    }

    @Test
    public void refusesAnEditThatChangesNothing() {
        assertTrue(refused("a", "", "b").contains("empty"));
        assertTrue(refused("a", "a", "a").contains("same"));
    }
}
