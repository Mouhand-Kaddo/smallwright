package dev.smallwright.controller;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.util.Log;
import com.google.gson.JsonArray;
import dev.smallwright.agent.ImageClient;
import dev.smallwright.agent.ModelChoice;
import dev.smallwright.agent.ModelClient;
import dev.smallwright.agent.ReasoningLevel;
import dev.smallwright.agent.WebPages;
import dev.smallwright.controller.ui.Fix;
import dev.smallwright.controller.ui.Labels;
import dev.smallwright.controller.ui.LiveRun;
import dev.smallwright.controller.ui.PlainSteps;
import dev.smallwright.controller.ui.Step;
import dev.smallwright.controller.ui.StepKind;
import dev.smallwright.project.ChatStore;
import dev.smallwright.project.ProjectIdentity;
import dev.smallwright.protocol.IBuildService;
import dev.smallwright.security.CredentialStore;
import dev.smallwright.skills.GitHubSkills;
import java.io.IOException;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Executor;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

final class RunCoordinator {
    static final String READY = "Your app is ready.";

    interface Listener {
        default void started(LiveRun live) {}

        default void steps(LiveRun live) {}

        default void chatSaved(String chatId) {}

        default void status(String message) {}

        default void offer(VerifiedArtifact artifact) {}

        default void reportUsed() {}

        default void saved(String source, Integer revision) {}

        default void waiting(List<String> notes) {}

        default void unsent(List<String> notes) {}

        default void failed(String message, String details, Fix fix) {}

        default void recoveryNote(String message) {}

        default void platformNeeded() {}

        default void changed() {}
    }

    private static final Listener DETACHED = new Listener() {};

    private static final String LEGACY_PROJECT = "counter-alpha";

    private final Context context;
    private final SharedPreferences versions;
    private final ChatStore chatStore;
    private final PlatformFiles platformFiles;
    private final Executor work;
    private final Executor main;
    private final RunNotices notices;
    private Supplier<IBuildService> worker = () -> null;
    private Listener listener = DETACHED;
    private ProjectIdentity running;
    private LiveRun liveSteps;

    private volatile String approvedContextSha256;

    private volatile ModelClient.Cancellation activeModelCall;
    private volatile StopToken activeStop;
    private volatile RunQuestion asking;
    private volatile PersonNotes notes;
    private volatile boolean builderInFront;
    private String notesChat;
    private List<String> waitingNotes = List.of();
    private List<String> unsentNotes = List.of();
    private boolean generationInProgress;
    private boolean buildInProgress;
    private boolean recoveryQueued;
    private RunJournal.Snapshot pendingRecovery;

    RunCoordinator(
            Context context,
            SharedPreferences versions,
            ChatStore chatStore,
            PlatformFiles platformFiles,
            Executor work,
            Executor main,
            RunNotices notices) {
        this.context = context;
        this.versions = versions;
        this.chatStore = chatStore;
        this.platformFiles = platformFiles;
        this.work = work;
        this.main = main;
        this.notices = notices;
    }

    void attach(Listener screen, Supplier<IBuildService> screenWorker) {
        listener = screen;
        worker = screenWorker;
        if (liveSteps != null) screen.steps(liveSteps);
        screen.waiting(waitingNotes);
    }

    void detach(Listener screen) {
        if (listener == screen) listener = DETACHED;
    }

    void builderInFront(boolean inFront) {
        builderInFront = inFront;
    }

    void viewing(String projectId, String chatId) {
        notices.viewing(projectId, chatId);
    }

    ProjectIdentity runningProject() {
        return isBusy() ? running : null;
    }

    void stopFromNotice(String runId) {
        if (notices.stops(runId) && stop() != null) listener.changed();
    }

    private void showLive(LiveRun next) {
        liveSteps = next;
        listener.steps(next);
        if (next != null && !next.getSteps().isEmpty()) {
            Step last = next.getSteps().get(next.getSteps().size() - 1);
            if (last.getKind() == StepKind.ASKING) notices.asking(last.getText());
            else notices.step(PlainSteps.of(last).getText());
        }
    }

    void restore(RunJournal.Snapshot pending) {
        pendingRecovery = pending;
    }

    RunJournal.Snapshot pendingRecovery() {
        return pendingRecovery;
    }

    boolean recoveryQueued() {
        return recoveryQueued;
    }

    boolean isBusy() {
        return generationInProgress || buildInProgress;
    }

    boolean takesNotes(String chatId) {
        PersonNotes open = notes;
        return generationInProgress
                && canStop()
                && open != null
                && open.isOpen()
                && chatId != null
                && chatId.equals(notesChat);
    }

    boolean addNote(String chatId, String text) {
        PersonNotes open = notes;
        return takesNotes(chatId) && open.add(text);
    }

    void handBackUnsent() {
        if (listener == DETACHED || unsentNotes.isEmpty()) return;
        List<String> unsent = unsentNotes;
        unsentNotes = List.of();
        listener.unsent(unsent);
    }

    private void showWaiting(List<String> waiting) {
        waitingNotes = waiting;
        listener.waiting(waiting);
    }

    boolean canStop() {
        StopToken token = activeStop;
        return token != null && !token.requested;
    }

    StopToken.Result stop() {
        StopToken token = activeStop;
        StopToken.Result result = stopActive();
        if (result == null) return null;
        if (pendingRecovery != null
                && token.requested
                && pendingRecovery.runId.equals(token.runId)) {
            pendingRecovery = null;
            if (activeStop == token) activeStop = null;
        }
        return result;
    }

    StopToken.Result stopActive() {
        StopToken token = activeStop;
        if (token == null || token.requested) return null;
        return token.stop();
    }

    void answerQuestion(boolean add) {
        RunQuestion asked = asking;
        if (asked != null) asked.answer(add);
    }

    StopToken hold(ModelClient.Cancellation cancellation) {
        StopToken token = new StopToken(cancellation);
        activeModelCall = cancellation;
        activeStop = token;
        return token;
    }

    void release(StopToken token) {
        if (activeModelCall == token.model) activeModelCall = null;
        if (activeStop == token) activeStop = null;
    }

    int nextVersionCode(ProjectIdentity project) {
        int stored = versions.getInt(versionKey(project), 1);
        int journal = journal(project).maximumVersionCode();
        int installed = 0;
        try {
            long installedVersion =
                    context.getPackageManager()
                            .getPackageInfo(project.packageName(), 0)
                            .getLongVersionCode();
            if (installedVersion < 0 || installedVersion >= Integer.MAX_VALUE)
                throw new IllegalStateException("No generated version available");
            installed = (int) installedVersion;
        } catch (PackageManager.NameNotFoundException missing) {
        }
        return RunRecovery.nextVersionCode(stored, journal, installed);
    }

    int savedNextVersion(ProjectIdentity project) {
        return versions.getInt(versionKey(project), 1);
    }

    void raiseNextVersion(ProjectIdentity project, int next) {
        saveNextVersion(project, next - 1);
    }

    private static String versionKey(ProjectIdentity project) {
        return LEGACY_PROJECT.equals(project.id())
                ? "next_version"
                : "next_version:" + project.id();
    }

    private void saveNextVersion(ProjectIdentity project, int completedVersion) {
        if (completedVersion < 1 || completedVersion == Integer.MAX_VALUE)
            throw new IllegalStateException("No generated version available");
        int next = Math.max(versions.getInt(versionKey(project), 1), completedVersion + 1);
        if (!versions.edit().putInt(versionKey(project), next).commit())
            throw new IllegalStateException("Could not save generated version");
    }

    private RunJournal journal(ProjectIdentity project) {
        return new RunJournal(context.getApplicationContext(), project.id());
    }

    void build(
            ProjectIdentity project,
            ProjectSourceStore projectSource,
            String originatingChatId,
            String edited,
            int expectedRevision) {
        String manualBuildId = "manual_" + UUID.randomUUID().toString().replace("-", "");
        StopToken stopToken = new StopToken(null);
        activeStop = stopToken;
        buildInProgress = true;
        running = project;
        listener.offer(null);
        listener.changed();
        listener.status("Building on this phone...");
        try {
            work.execute(
                    () -> {
                        try {
                            stopToken.ensureActive();
                            int version = nextVersionCode(project);
                            int sourceRevision =
                                    projectSource.writeSource(
                                            expectedRevision,
                                            edited,
                                            originatingChatId,
                                            manualBuildId,
                                            version,
                                            chatStore);
                            main.execute(() -> listener.saved(null, sourceRevision));
                            stopToken.ensureActive();
                            VerifiedArtifact artifact =
                                    BuildRetry.run(
                                            () ->
                                                    new LocalBuildCoordinator(
                                                                    context, projectSource, project)
                                                            .buildCommittedRevision(
                                                                    sourceRevision,
                                                                    version,
                                                                    worker.get()),
                                            () -> !stopToken.requested,
                                            Thread::sleep);
                            stopToken.ensureActive();
                            stopToken.completion.finish(
                                    () -> !stopToken.requested,
                                    sourceRevision,
                                    artifact,
                                    (revision, verified) -> {
                                        projectSource.pinManualBuildArtifact(
                                                revision, verified, chatStore);
                                        saveNextVersion(project, version);
                                        SignedArtifactReceipt.publish(
                                                context, project, revision, version, verified);
                                    },
                                    (next, revision, buildId, tokens) -> {});
                            main.execute(
                                    () -> {
                                        if (!stopToken.requested) {
                                            listener.offer(artifact);
                                            listener.status(READY);
                                        }
                                    });
                        } catch (Exception exception) {
                            Log.w("SmallwrightBuild", "Local build failed", exception);
                            main.execute(
                                    () -> {
                                        FailureHelp help = FailureHelp.build(exception);
                                        if (stopToken.requested)
                                            listener.status(
                                                    "The build was stopped. No new app is ready.");
                                        else
                                            listener.failed(
                                                    "The build failed. " + help.reason,
                                                    help.details,
                                                    help.fix);
                                    });
                        } finally {
                            main.execute(
                                    () -> {
                                        buildInProgress = false;
                                        if (activeStop == stopToken) activeStop = null;
                                        listener.changed();
                                    });
                        }
                    });
        } catch (RuntimeException scheduling) {
            buildInProgress = false;
            if (activeStop == stopToken) activeStop = null;
            listener.changed();
            listener.status("Could not start the build. No new app is ready.");
        }
    }

    void resumePendingBuild(
            ProjectIdentity project,
            ProjectSourceStore projectSource,
            IBuildService connectedWorker) {
        RunJournal.Snapshot pending = pendingRecovery;
        if (pending == null || connectedWorker == null || recoveryQueued) return;
        RunJournal journal = journal(project);
        StopToken stopToken = new StopToken(null, journal, pending.runId);
        activeStop = stopToken;
        recoveryQueued = true;
        buildInProgress = true;
        running = project;
        listener.changed();
        listener.status("Building the saved version on this phone...");
        try {
            work.execute(
                    () -> {
                        try {
                            stopToken.ensureActive();
                            if (projectSource.revision() != pending.sourceRevision
                                    || pending.versionCode == null)
                                throw new IllegalStateException("Saved source revision changed");
                            VerifiedArtifact artifact =
                                    new LocalBuildCoordinator(context, projectSource, project)
                                            .buildRecoveredRevision(
                                                    pending.sourceRevision,
                                                    pending.versionCode,
                                                    pending.buildId,
                                                    connectedWorker,
                                                    () -> !stopToken.requested,
                                                    () ->
                                                            main.execute(
                                                                    () -> {
                                                                        if (!stopToken.requested)
                                                                            listener.status(
                                                                                    "Waiting for the compiler to finish its current build. Stop is available.");
                                                                    }));
                            stopToken.completion.finish(
                                    () -> !stopToken.requested,
                                    pending.sourceRevision,
                                    artifact,
                                    (revision, verified) -> {
                                        saveNextVersion(project, pending.versionCode);
                                        SignedArtifactReceipt.publish(
                                                context,
                                                project,
                                                revision,
                                                pending.versionCode,
                                                verified);
                                    },
                                    (next, revision, buildId, tokens) ->
                                            journal.advance(
                                                    pending.runId,
                                                    pending.sequence,
                                                    next,
                                                    revision,
                                                    buildId,
                                                    tokens));
                            main.execute(
                                    () -> {
                                        if (!stopToken.requested) {
                                            pendingRecovery = null;
                                            listener.offer(artifact);
                                            listener.recoveryNote(null);
                                            listener.status(
                                                    "The saved version is built. Tap "
                                                            + Labels.INSTALL
                                                            + " to test it.");
                                        }
                                    });
                        } catch (Exception failure) {
                            try {
                                RunJournal.Snapshot current = journal.load(pending.runId);
                                if (!(failure instanceof WorkerBusyFailure)
                                        && !stopToken.completion.isFinished()
                                        && current.sequence == pending.sequence
                                        && current.state == RunJournal.State.BUILDING)
                                    journal.advance(
                                            pending.runId,
                                            current.sequence,
                                            RunJournal.State.FAILED,
                                            current.sourceRevision,
                                            null,
                                            null);
                            } catch (Exception journalFailure) {
                                failure.addSuppressed(journalFailure);
                            }
                            main.execute(
                                    () -> {
                                        boolean workerBusy =
                                                failure instanceof WorkerBusyFailure
                                                        && !stopToken.requested;
                                        pendingRecovery = workerBusy ? pending : null;
                                        String note =
                                                workerBusy
                                                        ? "The build worker is still busy. Retry the saved build, or tap Stop to keep it for later."
                                                        : stopToken.requested
                                                                ? "The saved build was stopped. No new app is ready."
                                                                : stopToken.completion.isFinished()
                                                                        ? "Your app was built, but the chat could not be saved. Close and open Smallwright to get it back."
                                                                        : "Your app is still saved, but its interrupted build failed. "
                                                                                + FailureHelp.build(
                                                                                                failure)
                                                                                        .reason;
                                        listener.recoveryNote(note);
                                        if (workerBusy
                                                || stopToken.requested
                                                || stopToken.completion.isFinished())
                                            listener.status(note);
                                        else {
                                            FailureHelp help = FailureHelp.build(failure);
                                            listener.failed(note, help.details, help.fix);
                                        }
                                    });
                        } finally {
                            main.execute(
                                    () -> {
                                        buildInProgress = false;
                                        recoveryQueued = false;
                                        if (stopToken.requested && pendingRecovery == pending)
                                            pendingRecovery = null;
                                        if (activeStop == stopToken
                                                && (pendingRecovery == null || stopToken.requested))
                                            activeStop = null;
                                        listener.changed();
                                    });
                        }
                    });
        } catch (RuntimeException scheduling) {
            buildInProgress = false;
            recoveryQueued = false;
            if (activeStop == stopToken) activeStop = null;
            listener.changed();
            listener.status("Could not start the saved build. Your app is still saved.");
        }
    }

    void send(
            ProjectIdentity project,
            ProjectSourceStore projectSource,
            ContextPreviewGate gate,
            String chatId,
            String request,
            String visibleRequest,
            String edited,
            int revision,
            ModelChoice model,
            ReasoningLevel reasoning,
            VerifiedArtifact offered,
            AttachedImages images)
            throws Exception {
        String refused = images.refusal(model);
        if (refused == null) refused = RunSettings.load(context).refusal(model);
        if (refused != null) throw new RunSkills.Refused(refused);
        if (!images.isEmpty()
                && chatId != null
                && chatStore.imageCount(project.id(), chatId) + images.count()
                        > ChatStore.MAX_CHAT_IMAGES)
            throw new RunSkills.Refused(
                    "This chat keeps as many pictures as it can. Start a new chat to send more."
                            + " Nothing was sent.");
        if (!isBusy() && !InterruptedRuns.writeUnsaved(journal(project), chatStore, project.id()))
            throw new RunSkills.Refused(GenerationFailure.CHAT_UNSAVED);
        ContextPreviewGate.Preview preview =
                gate.previewChat(chatId, request, revision, images, model.contextTokens);
        IBuildService approvedWorker = worker.get();
        if (isBusy() || approvedWorker == null) return;
        RunJournal runJournal = null;
        String runId = null;
        try {
            if (request.trim().isEmpty() || !edited.equals(projectSource.readSource()))
                throw new IllegalStateException();
            if (chatId == null) throw new IllegalStateException("Select a chat first");
            if (!chatId.equals(preview.chatId())) throw new IllegalStateException("Chat changed");
            String approved = gate.approve(preview, request, revision, images);
            approvedContextSha256 =
                    sha256Hex(approved.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            runJournal = journal(project);
            runId = "run_" + UUID.randomUUID().toString().replace("-", "");
            List<Step> thinking = List.of(new Step(StepKind.THINKING, "Thinking", ""));
            runJournal.create(
                    preview.revision(),
                    new RunJournal.Progress(
                            runId,
                            chatId,
                            visibleRequest,
                            chatStore.listMessages(project.id(), chatId).size(),
                            InterruptedRuns.steps(thinking)));
            RunJournal startedJournal = runJournal;
            String startedRunId = runId;
            ModelClient.Cancellation cancellation = new ModelClient.Cancellation();
            StopToken stopToken = new StopToken(cancellation, startedJournal, startedRunId);
            int[] buildVersion = {0};
            StepRun.Journal attempt =
                    new StepRun.Journal() {
                        private RunJournal.Snapshot snapshot = startedJournal.load(startedRunId);

                        @Override
                        public void advance(
                                RunJournal.State next,
                                int revision,
                                String buildId,
                                Integer reportedTokens) {
                            synchronized (stopToken.completion) {
                                if (next == RunJournal.State.CANCELLED) {
                                    RunJournal.Snapshot latest = startedJournal.load(startedRunId);
                                    if (latest.state == RunJournal.State.CANCELLED) {
                                        snapshot = latest;
                                        return;
                                    }
                                }
                                if (next == RunJournal.State.BUILDING && stopToken.requested)
                                    throw new IllegalStateException("Run stopped before a build");
                                if (next == RunJournal.State.READY_TO_TEST && stopToken.requested)
                                    throw new IllegalStateException(
                                            "Run stopped before artifact publication");
                                if (next == RunJournal.State.BUILDING)
                                    buildVersion[0] = nextVersionCode(project);
                                snapshot =
                                        startedJournal.advance(
                                                startedRunId,
                                                snapshot.sequence,
                                                next,
                                                revision,
                                                buildId,
                                                reportedTokens,
                                                next == RunJournal.State.BUILDING
                                                        ? buildVersion[0]
                                                        : null);
                            }
                        }
                    };
            activeModelCall = cancellation;
            activeStop = stopToken;
            PersonNotes runNotes =
                    new PersonNotes(waiting -> main.execute(() -> showWaiting(waiting)));
            notes = runNotes;
            notesChat = chatId;
            generationInProgress = true;
            running = project;
            listener.offer(null);
            listener.changed();
            liveSteps = new LiveRun(chatId, visibleRequest, thinking);
            listener.started(liveSteps);
            listener.status("");
            work.execute(
                    () ->
                            runSteps(
                                    model,
                                    reasoning,
                                    preview,
                                    approved,
                                    approvedWorker,
                                    cancellation,
                                    attempt,
                                    buildVersion,
                                    stopToken,
                                    chatId,
                                    visibleRequest,
                                    project,
                                    projectSource,
                                    offered,
                                    runNotes));
            notices.started(startedRunId, project.id(), project.title(), chatId);
        } catch (Exception failure) {
            if (runJournal != null && runId != null) {
                try {
                    RunJournal.Snapshot pending = runJournal.load(runId);
                    if (pending.state == RunJournal.State.DRAFT)
                        runJournal.advance(
                                runId,
                                pending.sequence,
                                RunJournal.State.FAILED,
                                pending.sourceRevision,
                                null,
                                null);
                    runJournal.saved(runId);
                } catch (Exception journalFailure) {
                    failure.addSuppressed(journalFailure);
                }
            }
            generationInProgress = false;
            notes = null;
            activeModelCall = null;
            activeStop = null;
            listener.offer(offered);
            showLive(null);
            listener.changed();
            listener.status("Could not start the request. Try again.");
        }
    }

    private static String sha256Hex(byte[] bytes) throws java.security.GeneralSecurityException {
        StringBuilder hex = new StringBuilder(64);
        for (byte value : MessageDigest.getInstance("SHA-256").digest(bytes))
            hex.append(Character.forDigit((value >> 4) & 15, 16))
                    .append(Character.forDigit(value & 15, 16));
        return hex.toString();
    }

    private void runSteps(
            ModelChoice model,
            ReasoningLevel reasoning,
            ContextPreviewGate.Preview preview,
            String approved,
            IBuildService approvedWorker,
            ModelClient.Cancellation cancellation,
            StepRun.Journal attempt,
            int[] buildVersion,
            StopToken stopToken,
            String chatId,
            String visibleRequest,
            ProjectIdentity project,
            ProjectSourceStore projectSource,
            VerifiedArtifact priorArtifact,
            PersonNotes runNotes) {
        GenerationFailure.Stage[] stage = {GenerationFailure.Stage.START};
        String[] providerFailure = {null};
        RunSteps live =
                new RunSteps(
                        chatId,
                        visibleRequest,
                        "Thinking",
                        snapshot -> {
                            remember(stopToken, snapshot);
                            main.execute(() -> showLive(snapshot));
                        },
                        snapshot ->
                                main.execute(
                                        () -> {
                                            liveSteps = snapshot;
                                            listener.steps(snapshot);
                                        }));
        VerifiedArtifact[] latestBuilt = {null};
        RunQuestion question = new RunQuestion(live, () -> !stopToken.requested);
        asking = question;
        StepRun stepRun =
                new StepRun(
                                projectSource,
                                stopToken.completion,
                                new LibraryTools(
                                        LibraryTools.repositories(context),
                                        RunSettings.asksBeforeLibraries(context)
                                                ? question
                                                : library -> true,
                                        platformFiles::verifiedJar),
                                RunSettings.load(context),
                                preview.skills(),
                                new SkillAdding(
                                        new GitHubSkills(GitHubSkills.PUBLIC),
                                        RunSettings.asksBeforeSkills(context)
                                                ? question::asks
                                                : null,
                                        project.title()),
                                new AppIcons(LauncherIcon::square, LauncherIcon::picture),
                                RequestRetry.standard(model.provider))
                        .notes(runNotes);
        if (AppLinkSources.applies(project.packageName()))
            stepRun.appLink(
                    new AppLink(
                            new AppLinkAndroid(context, project, () -> builderInFront),
                            new AppCrashReports(project.directory()),
                            project.packageName(),
                            model.readsImages,
                            model.shortName()));
        byte[] key = null;
        try {
            stage[0] = GenerationFailure.Stage.KEY;
            key =
                    (model.provider.isOpenRouter()
                                    ? CredentialStore.openRouter(context)
                                    : CredentialStore.server(context))
                            .load();
            if (key == null) throw new IOException("No saved model key");
            byte[] credential = key;
            ModelClient client = new ModelClient(model, reasoning).conversation(chatId);
            ImageClient images = new ImageClient();
            stage[0] = GenerationFailure.Stage.MODEL;
            StepRun.Model requests =
                    new StepRun.Model() {
                        @Override
                        public ModelClient.StepReply next(JsonArray messages, int promptTokens)
                                throws IOException {
                            return send(messages, promptTokens, false);
                        }

                        @Override
                        public ModelClient.StepReply summarize(JsonArray messages, int promptTokens)
                                throws IOException {
                            return send(messages, promptTokens, true);
                        }

                        @Override
                        public int contextTokens() {
                            return model.contextTokens;
                        }

                        @Override
                        public ImageClient.Image image(String prompt, ImageClient.Shape shape)
                                throws IOException {
                            if (!model.provider.isOpenRouter())
                                throw new IOException(ImageClient.NEEDS_OPENROUTER);
                            return images.make(credential, prompt, shape, cancellation);
                        }

                        @Override
                        public WebPages.Page webPage(String url) throws IOException {
                            return WebPages.PUBLIC.read(url, cancellation);
                        }

                        private ModelClient.StepReply send(
                                JsonArray messages, int promptTokens, boolean summary)
                                throws IOException {
                            stage[0] = GenerationFailure.Stage.MODEL;
                            providerFailure[0] = null;
                            try {
                                return summary
                                        ? client.completeSummary(
                                                credential,
                                                messages,
                                                promptTokens,
                                                cancellation,
                                                live::thought)
                                        : client.completeStep(
                                                credential,
                                                messages,
                                                promptTokens,
                                                cancellation,
                                                live::thought);
                            } catch (IOException modelError) {
                                providerFailure[0] =
                                        GenerationFailure.safeProviderMessage(modelError);
                                throw modelError;
                            }
                        }
                    };
            StepRun.Build localBuild =
                    (revision, buildId) -> {
                        stage[0] = GenerationFailure.Stage.BUILD;
                        if (!platformFiles.isPresent()) throw new StepRun.PlatformFilesMissing();
                        int version = buildVersion[0];
                        VerifiedArtifact built =
                                BuildRetry.run(
                                        () ->
                                                new LocalBuildCoordinator(
                                                                context, projectSource, project)
                                                        .buildCommittedRevision(
                                                                revision,
                                                                version,
                                                                buildId,
                                                                currentWorker(approvedWorker)),
                                        () -> !stopToken.requested,
                                        Thread::sleep);
                        built.verifyUnchanged();
                        saveNextVersion(project, version);
                        SignedArtifactReceipt.publish(context, project, revision, version, built);
                        latestBuilt[0] = built;
                        return built;
                    };
            BooleanSupplier active =
                    () -> !stopToken.requested && !Thread.currentThread().isInterrupted();
            StepRun.Outcome outcome =
                    stepRun.run(
                            approved,
                            preview.images(),
                            preview.revision(),
                            active,
                            requests,
                            localBuild,
                            attempt,
                            live);
            if (outcome.platformNeeded) main.execute(() -> listener.platformNeeded());
            boolean chatSaved =
                    finishRun(
                            project,
                            projectSource,
                            preview.revision(),
                            chatId,
                            outcome.revision,
                            visibleRequest,
                            preview.images(),
                            live.saved(),
                            outcome.round == null ? "assistant" : ChatStore.QUESTION,
                            outcome.round == null ? outcome.reply : outcome.round.saved(),
                            outcome.artifact == null ? null : READY);
            if (chatSaved) forget(stopToken);
            VerifiedArtifact offer = outcome.artifact != null ? outcome.artifact : priorArtifact;
            main.execute(
                    () -> {
                        if (stopToken.requested) {
                            notices.stopped();
                            return;
                        }
                        listener.offer(offer);
                        listener.reportUsed();
                        listener.changed();
                        listener.status("");
                        if (outcome.artifact != null
                                && !outcome.limitReached
                                && outcome.round == null) notices.built();
                        else notices.answered(outcome.reply);
                    });
        } catch (Exception failure) {
            int ended = preview.revision();
            try {
                ended = projectSource.revision();
            } catch (IOException ignored) {
            }
            String message =
                    GenerationFailure.runEnded(
                            stopToken.requested,
                            stopToken.completion.isFinished(),
                            failure,
                            stage[0],
                            providerFailure[0]);
            live.stopUnfinished(stopToken.requested ? "Stopped" : "Did not finish");
            boolean chatSaved =
                    finishRun(
                            project,
                            projectSource,
                            preview.revision(),
                            chatId,
                            ended,
                            visibleRequest,
                            preview.images(),
                            live.saved(),
                            "status",
                            message,
                            null);
            if (chatSaved) forget(stopToken);
            VerifiedArtifact offer = latestBuilt[0] != null ? latestBuilt[0] : priorArtifact;
            main.execute(
                    () -> {
                        listener.offer(offer);
                        if (stopToken.requested) listener.status(GenerationFailure.RUN_STOPPED);
                        else
                            listener.failed(
                                    message,
                                    FailureHelp.build(failure).details,
                                    GenerationFailure.fix(
                                            stopToken.completion.isFinished(), failure, stage[0]));
                        if (stopToken.requested) notices.stopped();
                        else notices.failed(message);
                    });
        } finally {
            if (key != null) Arrays.fill(key, (byte) 0);
            Log.i(
                    "SmallwrightRun",
                    "Run ended after "
                            + stepRun.requests()
                            + " model requests; reported cost "
                            + stepRun.costUsd().toPlainString()
                            + " USD; "
                            + stepRun.tokenCounts());
            if (activeModelCall == cancellation) activeModelCall = null;
            if (asking == question) asking = null;
            List<String> unsent = runNotes.close();
            String latestSource = null;
            Integer latestRevision = null;
            try {
                latestSource = projectSource.readSource();
                latestRevision = projectSource.revision();
            } catch (Exception ignored) {
            }
            String displayedSource = latestSource;
            Integer displayedRevision = latestRevision;
            main.execute(
                    () -> {
                        generationInProgress = false;
                        if (notes == runNotes) notes = null;
                        showLive(null);
                        unsentNotes = unsent;
                        handBackUnsent();
                        if (activeStop == stopToken) activeStop = null;
                        listener.saved(displayedSource, displayedRevision);
                        listener.changed();
                    });
        }
    }

    private IBuildService currentWorker(IBuildService approved) {
        if (approved.asBinder().isBinderAlive()) return approved;
        return worker.get();
    }

    private static void remember(StopToken run, LiveRun live) {
        try {
            run.journal.showed(run.runId, InterruptedRuns.steps(live.getSteps()));
        } catch (RuntimeException unrecorded) {
            Log.w("SmallwrightRun", "Could not record the run's steps", unrecorded);
        }
    }

    private static void forget(StopToken run) {
        try {
            run.journal.saved(run.runId);
        } catch (RuntimeException unrecorded) {
            Log.w("SmallwrightRun", "Could not record that the run's chat is saved", unrecorded);
        }
    }

    private void rememberChange(
            ProjectSourceStore projectSource,
            int startRevision,
            int revision,
            String chatId,
            String messageId,
            String request) {
        try {
            new BuilderChanges(projectSource, chatStore)
                    .recordRun(
                            startRevision,
                            revision,
                            chatId,
                            messageId,
                            request,
                            System.currentTimeMillis());
        } catch (IOException | RuntimeException unrecorded) {
            Log.w("SmallwrightRun", "Could not record the run's change for Undo", unrecorded);
        }
    }

    private boolean finishRun(
            ProjectIdentity project,
            ProjectSourceStore projectSource,
            int startRevision,
            String chatId,
            int revision,
            String user,
            AttachedImages userImages,
            String steps,
            String closingRole,
            String closing,
            String status) {
        String closedId = null;
        boolean saved = true;
        try {
            if (user != null)
                chatStore.appendMessage(
                        project.id(), chatId, "user", user, revision, userImages.bytes());
            if (steps != null)
                chatStore.appendMessage(project.id(), chatId, "tool", steps, revision);
            if (closingRole != null)
                closedId =
                        chatStore.appendMessage(
                                        project.id(), chatId, closingRole, closing, revision)
                                .id;
            if (status != null)
                chatStore.appendMessage(project.id(), chatId, "status", status, revision);
        } catch (IOException | IllegalArgumentException ignored) {
            saved = false;
            main.execute(
                    () ->
                            listener.status(
                                    "Could not save the latest chat status. "
                                            + "The project run history remains available."));
        }
        rememberChange(projectSource, startRevision, revision, chatId, closedId, user);
        main.execute(() -> listener.chatSaved(chatId));
        return saved;
    }
}
