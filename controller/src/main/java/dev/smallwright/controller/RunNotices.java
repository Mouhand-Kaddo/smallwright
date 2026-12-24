package dev.smallwright.controller;

final class RunNotices {
    interface Shade {
        void show(RunNotice notice);

        void clear();
    }

    private final Shade shade;
    private RunNotice current;
    private String viewedProject;
    private String viewedChat;
    private String question;

    RunNotices(Shade shade) {
        this.shade = shade;
    }

    void started(String runId, String projectId, String projectTitle, String chatId) {
        question = null;
        current = RunNotice.working(runId, projectId, projectTitle, chatId, "Thinking");
        shade.show(current);
    }

    void step(String text) {
        if (current == null || !current.going()) return;
        question = null;
        current = current.withStep(text);
        shade.show(current);
    }

    void asking(String text) {
        if (current == null || !current.going()) return;
        question = text;
        showQuestion();
    }

    private void showQuestion() {
        current = viewed(current) ? current.withStep(question) : current.asking(question);
        shade.show(current);
    }

    void built() {
        end(current == null ? null : current.done());
    }

    void answered(String reply) {
        end(current == null ? null : current.needsInput(reply));
    }

    void failed(String reason) {
        end(current == null ? null : current.failed(reason));
    }

    void stopped() {
        end(null);
    }

    boolean stops(String runId) {
        return current != null && current.going() && current.runId.equals(runId);
    }

    void viewing(String projectId, String chatId) {
        viewedProject = projectId;
        viewedChat = chatId;
        if (current == null) return;
        if (question != null) showQuestion();
        else if (!current.going() && viewed(current)) end(null);
    }

    private boolean viewed(RunNotice notice) {
        return notice.projectId.equals(viewedProject) && notice.chatId.equals(viewedChat);
    }

    private void end(RunNotice notice) {
        question = null;
        current = notice == null || viewed(notice) ? null : notice;
        if (current == null) shade.clear();
        else shade.show(current);
    }
}
