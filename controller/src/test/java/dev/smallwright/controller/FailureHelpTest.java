package dev.smallwright.controller;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.pm.PackageInstaller;
import dev.smallwright.controller.ui.Fix;
import dev.smallwright.protocol.CompilerDiagnostics;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.TreeMap;
import org.junit.Test;

public final class FailureHelpTest {
    private static final String WORKER_CACHE =
            "/data/user/0/dev.smallwright.worker/cache/active-build/";

    private static FailureHelp worker(String answer) {
        try {
            LocalBuildCoordinator.requireWorkerSuccess(answer);
        } catch (IOException failure) {
            return FailureHelp.build(failure);
        }
        throw new AssertionError("Not a failure: " + answer);
    }

    private static void shows(FailureHelp help, String reason, Fix fix) {
        assertEquals(reason, help.reason);
        assertEquals(fix, help.fix);
    }

    @Test
    public void anAppInstalledWithAnotherKeyOffersToReplaceIt() {
        ProjectSigner.InstalledWithOtherKey failure = new ProjectSigner.InstalledWithOtherKey();
        shows(
                FailureHelp.build(failure),
                "An older copy of this app is on your phone, and Android cannot update it.",
                Fix.REMOVE_OLD_APP);
        GenerationFailure.Stage build = GenerationFailure.Stage.BUILD;
        assertEquals(
                "The build could not finish. An older copy of this app is on your phone, and"
                        + " Android cannot update it. Changes the builder saved remain.",
                GenerationFailure.runEnded(false, false, failure, build, null));
        assertEquals(Fix.REMOVE_OLD_APP, GenerationFailure.fix(false, failure, build));
        assertNull(GenerationFailure.fix(true, failure, build));
        assertNull(GenerationFailure.fix(false, failure, GenerationFailure.Stage.MODEL));
        assertEquals(
                Fix.FREE_SPACE,
                GenerationFailure.fix(
                        false,
                        new StepRun.StorageFull(new IOException("ENOSPC")),
                        GenerationFailure.Stage.MODEL));
    }

    @Test
    public void codeMistakesAreNamedOnlyToTheBuilder() throws Exception {
        FailureHelp many = mistakes(67108964, "", 3);
        shows(many, "The app's code has a mistake.", Fix.ASK_BUILDER);
        assertTrue(
                many.details.startsWith(
                        "The app's code has a mistake in Main.java line 1: undefined method, and 2"
                                + " more."));
        for (int line = 1; line <= 3; line++)
            assertTrue(many.details.contains("java/app/Main.java:" + line + ": "));
        FailureHelp one = mistakes(268435846, "The import a.b cannot be resolved", 1);
        shows(one, "The app's code has a mistake.", Fix.ASK_BUILDER);
        assertTrue(
                one.details.startsWith(
                        "The app's code has a mistake in Main.java line 1: import not found."));
        shows(worker("COMPILE_ERROR"), "The app's code has a mistake.", Fix.ASK_BUILDER);
    }

    @Test
    public void aMistakeWithoutANameIsDescribedToTheBuilder() throws Exception {
        FailureHelp described = mistakes(268435848, "The import a.b is ambiguous.", 2);
        shows(described, "The app's code has a mistake.", Fix.ASK_BUILDER);
        assertTrue(
                described.details.startsWith(
                        "The app's code has a mistake in Main.java line 1: The import a.b is"
                                + " ambiguous, and 1 more."));
        FailureHelp bare = mistakes(268435848, "", 1);
        shows(bare, "The app's code has a mistake.", Fix.ASK_BUILDER);
        assertTrue(bare.details.startsWith("The app's code has a mistake in Main.java line 1."));
    }

    private static FailureHelp mistakes(int id, String message, int count) throws Exception {
        TreeMap<String, byte[]> sources = new TreeMap<>();
        sources.put("java/app/Main.java", "a\nb\nc\n".getBytes(StandardCharsets.UTF_8));
        List<CompilerDiagnostics.Problem> problems = new ArrayList<>();
        for (int line = 1; line <= count; line++)
            problems.add(new CompilerDiagnostics.Problem(0, id, 50, line, message));
        CompilerDiagnostics.Report report =
                CompilerDiagnostics.create(
                        CompilerDiagnostics.sourceSetSha256(sources), problems, false);
        return FailureHelp.build(
                new JavaCompileFailure(CompilerDiagnostics.decode(report.toBytes(), sources)));
    }

    @Test
    public void resourceMistakesAreNamedOnlyToTheBuilderWithoutPrivateFolders() {
        FailureHelp own =
                worker(
                        "ERROR: Packaged AAPT2 failed: "
                                + WORKER_CACHE
                                + "res/layout/main.xml:5: error: resource string/hello not found.\n"
                                + "error: failed linking references.");
        shows(own, "The app's screens or texts have a mistake.", Fix.ASK_BUILDER);
        assertTrue(
                own.details.startsWith(
                        "The app's screens or texts have a mistake in res/layout/main.xml line 5:"
                                + " resource string/hello not found."));
        assertTrue(own.details.contains("failed linking references"));
        assertFalse(own.details.contains("/data/"));
        FailureHelp library =
                worker(
                        "ERROR: Packaged AAPT2 failed: "
                                + WORKER_CACHE
                                + "libraries/1/res/values/a.xml:2: error: bad value in "
                                + WORKER_CACHE
                                + "libraries/1/res/values/a.xml");
        shows(library, "The app's screens or texts have a mistake.", Fix.ASK_BUILDER);
        assertTrue(library.details.contains("bad value in a.xml"));
        shows(
                worker("ERROR: Packaged AAPT2 failed: "),
                "The app's screens or texts have a mistake.",
                Fix.ASK_BUILDER);
    }

    @Test
    public void everyWorkerAnswerHasItsFix() {
        assertEquals(Fix.BUILD_AGAIN, worker("ERROR: Worker busy").fix);
        assertEquals(Fix.BUILD_AGAIN, worker("SNAPSHOT_TIMEOUT").fix);
        assertEquals(Fix.BUILD_AGAIN, worker("ERROR: Packaged AAPT2 timed out").fix);
        assertEquals(
                Fix.FREE_SPACE,
                worker("ERROR: write failed: ENOSPC (No space left on device)").fix);
        assertEquals(Fix.FREE_SPACE, worker("ERROR: Could not create build scratch directory").fix);
        assertEquals(Fix.ASK_BUILDER, worker("ERROR: Generated APK exceeds size limit").fix);
        shows(
                worker("ERROR: Compilation failed to complete"),
                "The build worker reported a problem: Compilation failed to complete.",
                Fix.ASK_BUILDER);
    }

    @Test
    public void setupLibrariesAndUnknownFailuresHaveTheirFix() {
        assertEquals(Fix.GET_PLATFORM, FailureHelp.build(new StepRun.PlatformFilesMissing()).fix);
        assertEquals(
                Fix.GET_PLATFORM,
                FailureHelp.build(
                                new IOException(
                                        "The Android platform files are missing or changed"))
                        .fix);
        String libraries = "The project's libraries could not be prepared: ";
        assertEquals(
                Fix.CONNECT,
                FailureHelp.build(
                                new IOException(
                                        libraries
                                                + "Could not reach Maven Central for a.pom: the"
                                                + " phone may be offline"))
                        .fix);
        assertEquals(
                Fix.ASK_BUILDER,
                FailureHelp.build(new IOException(libraries + "a:b:1 is not on Maven Central"))
                        .fix);
        shows(
                FailureHelp.build(new IllegalStateException("secret text")),
                "Something unexpected went wrong.",
                Fix.BUILD_AGAIN);
        shows(
                FailureHelp.build(new IOException()),
                "Something unexpected went wrong.",
                Fix.BUILD_AGAIN);
        assertEquals(
                Fix.REINSTALL_WORKER,
                FailureHelp.build(new SecurityException("Unauthorized build worker caller")).fix);
    }

    @Test
    public void installFailuresHaveTheirFix() {
        int aborted = PackageInstaller.STATUS_FAILURE_ABORTED;
        shows(
                FailureHelp.install(aborted, "INSTALL_FAILED_ABORTED: User rejected", false),
                "Installation cancelled.",
                null);
        shows(
                FailureHelp.install(aborted, "INSTALL_FAILED_VERIFICATION_FAILURE", false),
                "The phone's app check, usually Play Protect, blocked the installation.",
                null);
        int conflict = PackageInstaller.STATUS_FAILURE_CONFLICT;
        String otherKey = "INSTALL_FAILED_UPDATE_INCOMPATIBLE: signatures do not match";
        assertEquals(Fix.REMOVE_OLD_APP, FailureHelp.install(conflict, otherKey, false).fix);
        assertEquals(Fix.REINSTALL_WORKER, FailureHelp.install(conflict, otherKey, true).fix);
        assertEquals(
                Fix.FREE_SPACE,
                FailureHelp.install(PackageInstaller.STATUS_FAILURE_STORAGE, null, false).fix);
        assertEquals(
                Fix.BUILD_AGAIN,
                FailureHelp.install(
                                PackageInstaller.STATUS_FAILURE_INVALID,
                                "INSTALL_FAILED_VERSION_DOWNGRADE",
                                false)
                        .fix);
        shows(
                FailureHelp.install(PackageInstaller.STATUS_FAILURE, null, false),
                "Installation failed.",
                null);
        assertEquals(
                Fix.BUILD_AGAIN,
                FailureHelp.installStart(new IOException("Artifact changed after verification"))
                        .fix);
    }
}
