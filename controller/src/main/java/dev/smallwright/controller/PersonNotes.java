package dev.smallwright.controller;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

final class PersonNotes {
    static final int MAX_BYTES = 32 * 1024;
    static final int MAX_RUN_BYTES = 512 * 1024;
    static final int MAX_WAITING = 20;

    private final Consumer<List<String>> changed;
    private final List<String> waiting = new ArrayList<>();
    private int runBytes;
    private boolean closed;

    PersonNotes(Consumer<List<String>> changed) {
        this.changed = changed;
    }

    static boolean fits(String text) {
        return text.getBytes(StandardCharsets.UTF_8).length <= MAX_BYTES;
    }

    synchronized boolean add(String text) {
        if (closed || text.isBlank() || !fits(text) || waiting.size() == MAX_WAITING) return false;
        int bytes = text.getBytes(StandardCharsets.UTF_8).length;
        if (runBytes + bytes > MAX_RUN_BYTES) return false;
        runBytes += bytes;
        waiting.add(text.trim());
        changed.accept(List.copyOf(waiting));
        return true;
    }

    synchronized List<String> take() {
        if (waiting.isEmpty()) return List.of();
        List<String> taken = List.copyOf(waiting);
        waiting.clear();
        changed.accept(List.of());
        return taken;
    }

    synchronized List<String> takeOrClose() {
        if (waiting.isEmpty()) closed = true;
        return take();
    }

    synchronized List<String> close() {
        closed = true;
        return take();
    }

    synchronized boolean isOpen() {
        return !closed;
    }
}
