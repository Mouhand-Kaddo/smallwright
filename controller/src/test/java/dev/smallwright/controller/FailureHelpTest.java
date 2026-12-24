package dev.smallwright.controller;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.pm.PackageInstaller;

import dev.smallwright.protocol.CompilerDiagnostics;

import org.junit.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.TreeMap;

public final class FailureHelpTest {
    private static final String WORKER_CACHE =
            "/data/user/0/dev.smallwright.worker/cache/active-build/";

    /** The failure the controller raises for this answer from the worker. */
    private static String worker(String answer) {
        try {
            LocalBuildCoordinator.requireWorkerSuccess(answer);
        } catch (IOException failure) {
            return FailureHelp.build(failure).toString();
        }
        throw new AssertionError("Not a failure: " + answer);
    }

    private static void has(String text, String... parts) {
        for (String part : parts) assertTrue(text, text.contains(part));
    }

    @Test
    public void anAppInstalledWithAnotherKeySaysWhyAndWhatUninstallingCosts() {
        String help = FailureHelp.build(new ProjectSigner.InstalledWithOtherKey()).toString();
        has(help, "signed with a different key", "Uninstall that copy", "deletes its saved data");
        String run =
                GenerationFailure.runEnded(
                        false,
                        false,
                        new ProjectSigner.InstalledWithOtherKey(),
                        GenerationFailure.Stage.BUILD,
                        null);
        assertEquals(
                "The builder stopped during a build on this phone. "
                        + help
                        + " Changes it saved remain; send a message to continue.",
                run);
    }

    @Test
    public void compileErrorsNameTheFirstLinesInPlainWords() throws Exception {
        TreeMap<String, byte[]> sources = new TreeMap<>();
        sources.put("java/app/Main.java", "a\nb\nc\nd\n".getBytes(StandardCharsets.UTF_8));
        List<CompilerDiagnostics.Problem> problems = new ArrayList<>();
        for (int line = 1; line <= 4; line++)
            problems.add(new CompilerDiagnostics.Problem(0, 67108964, 50, line));
        CompilerDiagnostics.Report report =
                CompilerDiagnostics.create(
                        CompilerDiagnostics.sourceSetSha256(sources), problems, false);
        String help =
                FailureHelp.build(
                                new JavaCompileFailure(
                                        CompilerDiagnostics.decode(report.toBytes(), sources)))
                        .toString();
        has(help, "Main.java line 1: undefined method.", "Main.java line 3:", "And 1 more.");
        assertFalse(help, help.contains("line 4"));
        has(worker("COMPILE_ERROR"), "The Java code has errors. Ask the builder");
    }

    @Test
    public void resourceErrorsNameTheProjectFileWithoutPrivateFolders() {
        String help =
                worker(
                        "ERROR: Packaged AAPT2 failed: "
                                + WORKER_CACHE
                                + "res/layout/main.xml:5: error: resource string/hello not found.\n"
                                + "error: failed linking references.");
        has(help, "in res/layout/main.xml line 5: resource string/hello not found. Ask");
        assertFalse(help, help.contains("/data/"));
        String library =
                worker(
                        "ERROR: Packaged AAPT2 failed: "
                                + WORKER_CACHE
                                + "libraries/1/res/values/a.xml:2: error: bad value in "
                                + WORKER_CACHE
                                + "libraries/1/res/values/a.xml");
        assertFalse(library, library.contains("/data/") || library.contains("line 2"));
        has(library, "bad value in a.xml.");
        has(worker("ERROR: Packaged AAPT2 failed: "), "manifest have an error. Ask");
    }

    @Test
    public void workerAnswersSayWhatToDo() {
        has(worker("ERROR: Worker busy"), "another build", "Wait a little");
        has(worker("SNAPSHOT_TIMEOUT"), "took too long", "Close other apps");
        has(worker("ERROR: Packaged AAPT2 timed out"), "took too long");
        has(worker("ERROR: write failed: ENOSPC (No space left on device)"), "storage is full");
        has(worker("ERROR: Could not create build scratch directory"), "low on storage");
        has(worker("ERROR: Generated APK exceeds size limit"), "too large", "smaller pictures");
        has(worker("ERROR: Input exceeds size limit"), "too large");
        has(
                worker("ERROR: Compilation failed to complete"),
                "The build worker reported: Compilation failed to complete. Build again.");
    }

    @Test
    public void setupLibrariesAndUnknownFailuresSayWhatToDo() {
        has(
                FailureHelp.build(new StepRun.PlatformFilesMissing()).toString(),
                "Get Android platform files");
        has(
                FailureHelp.build(
                                new IOException(
                                        "The Android platform files are missing or changed"))
                        .toString(),
                "Get Android platform files");
        has(
                FailureHelp.build(
                                new IOException(
                                        "The project's libraries could not be prepared: Could not"
                                                + " reach Maven Central for a.pom: the phone may be"
                                                + " offline"))
                        .toString(),
                "the phone may be offline. Check the phone's Internet connection");
        String unknown = FailureHelp.build(new IllegalStateException("secret text")).toString();
        has(unknown, "(IllegalStateException)", "Build again");
        assertFalse(unknown, unknown.contains("secret"));
        has(FailureHelp.build(new IOException()).toString(), "(IOException)");
    }

    @Test
    public void installFailuresSayWhatToDo() {
        int aborted = PackageInstaller.STATUS_FAILURE_ABORTED;
        assertEquals(
                "Installation cancelled.",
                FailureHelp.install(aborted, "INSTALL_FAILED_ABORTED: User rejected", false));
        has(
                FailureHelp.install(aborted, "INSTALL_FAILED_VERIFICATION_FAILURE", false),
                "Play Protect",
                "tap Install on this phone again");
        int conflict = PackageInstaller.STATUS_FAILURE_CONFLICT;
        String otherKey = "INSTALL_FAILED_UPDATE_INCOMPATIBLE: signatures do not match";
        has(FailureHelp.install(conflict, otherKey, false), "Uninstall that copy", "saved data");
        has(FailureHelp.install(conflict, otherKey, true), "Uninstall Smallwright Worker");
        has(
                FailureHelp.install(PackageInstaller.STATUS_FAILURE_STORAGE, null, false),
                "Free some space");
        has(
                FailureHelp.install(
                        PackageInstaller.STATUS_FAILURE_INVALID,
                        "INSTALL_FAILED_VERSION_DOWNGRADE",
                        false),
                "Build again");
        has(FailureHelp.install(PackageInstaller.STATUS_FAILURE_BLOCKED, null, false), "blocked");
        String unknown = FailureHelp.install(PackageInstaller.STATUS_FAILURE, null, false);
        assertFalse(unknown, unknown.contains("null"));
        has(
                FailureHelp.installStart(new IOException("Artifact changed after verification")),
                "Build again");
    }
}
