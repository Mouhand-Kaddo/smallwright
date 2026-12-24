package dev.smallwright.controller;

import java.util.ArrayList;
import java.util.List;

final class TextEdit {
    private static final int MAX_SHOWN_LINES = 12;
    private static final int MAX_SHOWN_CHARS = 200;
    private static final int MAX_LISTED_PLACES = 20;

    static final class Refused extends Exception {
        Refused(String why) {
            super(why, null, false, false);
        }
    }

    private record Range(int start, int end) {}

    private record Line(int start, int end, int next, String text) {}

    final String text;
    final int replaced;

    private TextEdit(String text, int replaced) {
        this.text = text;
        this.replaced = replaced;
    }

    static TextEdit apply(
            String path, String text, String oldText, String newText, boolean everywhere)
            throws Refused {
        if (oldText.isEmpty()) throw new Refused("old_text is empty.");
        if (oldText.equals(newText))
            throw new Refused("old_text and new_text are the same, so nothing would change.");
        List<Range> found = exact(text, oldText, everywhere ? oldText.length() : 1);
        if (found.isEmpty() && !oldText.isBlank()) found = byLine(text, oldText);
        if (found.isEmpty())
            throw new Refused("old_text does not occur in " + path + ". " + nearest(text, oldText));
        if (found.size() > 1 && !everywhere)
            throw new Refused(
                    "old_text occurs more than once in "
                            + path
                            + ", at lines "
                            + places(text, found)
                            + ". Include more of the surrounding lines so it occurs exactly once,"
                            + " or set replace_all to change every one.");
        StringBuilder edited = new StringBuilder();
        int from = 0;
        String replacement = text.contains("\r\n") ? withCrLf(newText) : newText;
        for (Range range : found) {
            edited.append(text, from, range.start).append(replacement);
            from = range.end;
        }
        return new TextEdit(edited.append(text.substring(from)).toString(), found.size());
    }

    private static List<Range> exact(String text, String oldText, int advance) {
        List<Range> found = new ArrayList<>();
        for (int at = text.indexOf(oldText); at >= 0; at = text.indexOf(oldText, at)) {
            found.add(new Range(at, at + oldText.length()));
            at += advance;
        }
        return found;
    }

    private static List<Range> byLine(String text, String oldText) {
        List<Line> lines = lines(text);
        List<Line> wanted = lines(oldText);
        boolean wholeLines = oldText.endsWith("\n");
        if (wholeLines) wanted.remove(wanted.size() - 1);
        List<Range> found = new ArrayList<>();
        for (int first = 0; first + wanted.size() <= lines.size(); first++) {
            if (!matches(lines, first, wanted)) continue;
            Line last = lines.get(first + wanted.size() - 1);
            if (wholeLines && last.next == last.end) continue;
            found.add(new Range(lines.get(first).start, wholeLines ? last.next : last.end));
            first += wanted.size() - 1;
        }
        return found;
    }

    private static boolean matches(List<Line> lines, int first, List<Line> wanted) {
        for (int index = 0; index < wanted.size(); index++)
            if (!plain(lines.get(first + index).text).equals(plain(wanted.get(index).text)))
                return false;
        return true;
    }

    private static String plain(String line) {
        return line.replaceAll("[\u2018\u2019\u201A\u201B]", "'")
                .replaceAll("[\u201C\u201D\u201E\u201F]", "\"")
                .replaceAll("[\u2010-\u2015\u2212]", "-")
                .replaceAll("[\u00A0\u2002-\u200A\u202F\u205F\u3000]", " ")
                .stripTrailing();
    }

    private static List<Line> lines(String text) {
        List<Line> lines = new ArrayList<>();
        int start = 0;
        while (true) {
            int feed = text.indexOf('\n', start);
            int end = feed < 0 ? text.length() : feed;
            if (feed > start && text.charAt(feed - 1) == '\r') end--;
            lines.add(
                    new Line(
                            start,
                            end,
                            feed < 0 ? text.length() : feed + 1,
                            text.substring(start, end)));
            if (feed < 0) return lines;
            start = feed + 1;
        }
    }

    private static String nearest(String text, String oldText) {
        List<Line> lines = lines(text);
        List<Line> wanted = lines(oldText);
        int best = -1;
        int bestScore = 0;
        for (int first = 0; first < lines.size(); first++) {
            int score = 0;
            for (int index = 0; index < wanted.size() && first + index < lines.size(); index++) {
                String line = plain(wanted.get(index).text).strip();
                if (!line.isEmpty() && line.equals(plain(lines.get(first + index).text).strip()))
                    score++;
            }
            if (score > bestScore) {
                best = first;
                bestScore = score;
            }
        }
        if (best < 0) return "Read the file again and copy the exact text.";
        int end = Math.min(lines.size(), best + Math.min(wanted.size(), MAX_SHOWN_LINES));
        StringBuilder shown =
                new StringBuilder("The closest text is at line ")
                        .append(best + 1)
                        .append(". It reads:\n");
        for (int index = best; index < end; index++) {
            String line = lines.get(index).text;
            shown.append(
                            line.length() <= MAX_SHOWN_CHARS
                                    ? line
                                    : line.substring(0, MAX_SHOWN_CHARS) + "…")
                    .append('\n');
        }
        return shown.append("Copy the text as the file has it.").toString();
    }

    private static String places(String text, List<Range> found) {
        List<String> numbers = new ArrayList<>();
        int line = 1;
        int from = 0;
        for (Range range : found) {
            if (numbers.size() == MAX_LISTED_PLACES) {
                numbers.add("more");
                break;
            }
            for (; from < range.start; from++) if (text.charAt(from) == '\n') line++;
            numbers.add(Integer.toString(line));
        }
        return String.join(", ", numbers);
    }

    private static String withCrLf(String text) {
        return text.replace("\r\n", "\n").replace("\n", "\r\n");
    }
}
