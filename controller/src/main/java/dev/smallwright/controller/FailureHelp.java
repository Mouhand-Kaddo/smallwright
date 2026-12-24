package dev.smallwright.controller;
import android.content.pm.PackageInstaller;
import dev.smallwright.controller.ui.Fix;
import dev.smallwright.protocol.CompilerDiagnostics;
import dev.smallwright.security.ContextFilter;
import java.io.IOException;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Why a build or an installation failed, in a few plain words, and the one tap that fixes it. */
final class FailureHelp {
    static final String CANCELLED = "Installation cancelled.";
    private static final int MAX_DETAIL_CHARS = 200;

    /** An AAPT2 error in one of the project's own files. */
    private static final Pattern PROJECT_FILE_ERROR =
            Pattern.compile("(?:.*/)?(res/[^\\s:]+|AndroidManifest\\.xml):(\\d+):.*?error: (.+)");

    private static final Pattern PRIVATE_DIRECTORY = Pattern.compile("/(?:data|storage)/\\S*/");

    /** What went wrong, for the person. */
    final String reason;

    /** What the button under the reason does, or null when there is nothing to offer. */
    final Fix fix;

    private FailureHelp(String reason, Fix fix) {
        this.reason = reason;
        this.fix = fix;
    }

    /** The build worker died, stalled or lost its connection; the project is not at fault. */
    static boolean workerStumbled(Throwable failure) {
        if (failure instanceof android.os.DeadObjectException) return true;
        String message = failure.getMessage() == null ? "" : failure.getMessage();
        return message.equals("Worker is not connected")
                || message.startsWith("Worker snapshot transfer timed out");
    }

    static FailureHelp build(Throwable failure) {
        if (StepRun.StorageFull.causedBy(failure))
            return new FailureHelp("Your phone's storage is full.", Fix.FREE_SPACE);
        if (failure instanceof ProjectSigner.InstalledWithOtherKey) return oldCopy();
        if (failure instanceof WorkerBusyFailure)
            return new FailureHelp("The build worker is still busy.", Fix.BUILD_AGAIN);
        if (failure instanceof JavaCompileFailure)
            return new FailureHelp(
                    "The app's code has a mistake" + compileError((JavaCompileFailure) failure),
                    Fix.ASK_BUILDER);
        String message = failure.getMessage() == null ? "" : failure.getMessage();
        if (failure instanceof android.os.RemoteException
                || message.contains("REQUEST_TIMEOUT")
                || workerStumbled(failure))
            return new FailureHelp(
                    "The build worker stopped. Closing other apps can help.", Fix.BUILD_AGAIN);
        if (failure instanceof StepRun.PlatformFilesMissing
                || message.contains("platform files are missing")
                || message.contains("platform files are not on this phone"))
            return new FailureHelp(
                    "The Android platform files are missing or damaged.", Fix.GET_PLATFORM);
        if (message.contains("timed out"))
            return new FailureHelp("The build took too long.", Fix.BUILD_AGAIN);
        if (message.startsWith("The project's libraries could not be prepared"))
            return message.contains("Could not reach")
                    ? new FailureHelp(
                            "A library could not be downloaded. The phone may be offline.",
                            Fix.CONNECT)
                    : new FailureHelp(sentence(message), Fix.ASK_BUILDER);
        if (message.contains("size limit") || message.contains("invalid artifact size"))
            return new FailureHelp(
                    "The app or one of its files is too large. An app may be at most 32 MB.",
                    Fix.ASK_BUILDER);
        if (message.contains("Packaged AAPT2 failed"))
            return new FailureHelp(
                    "The app's screens or texts have a mistake" + resourceError(message),
                    Fix.ASK_BUILDER);
        if (message.startsWith("ERROR: Could not create"))
            return new FailureHelp("The phone may be low on storage.", Fix.FREE_SPACE);
        if (message.equals("Stale project revision")
                || message.equals("Saved source revision changed")
                || message.equals("Project is busy"))
            return new FailureHelp("The project changed during the build.", Fix.BUILD_AGAIN);
        if (message.contains("Unauthorized build worker caller"))
            return new FailureHelp(
                    "The build worker does not match this copy of Smallwright.",
                    Fix.REINSTALL_WORKER);
        if (failure instanceof ArtifactValidator.Refused)
            return new FailureHelp(
                    "The finished app was refused: " + sentence(message), Fix.ASK_BUILDER);
        if (message.startsWith("ERROR: "))
            return new FailureHelp(
                    "The build worker reported: " + sentence(message.substring(7)),
                    Fix.ASK_BUILDER);
        if (failure instanceof IOException && !message.isEmpty())
            return new FailureHelp(sentence(message), Fix.BUILD_AGAIN);
        return new FailureHelp(
                "Something unexpected went wrong (" + failure.getClass().getSimpleName() + ").",
                Fix.BUILD_AGAIN);
    }

    /**
     * What an unsuccessful {@link PackageInstaller} status means. Android's own text is read first:
     * one public status covers several causes, and a blocked app arrives as an aborted install. No
     * button is offered where the Install button already on screen is the way to try again.
     */
    static FailureHelp install(int status, String message, boolean worker) {
        String detail = message == null ? "" : message;
        if (detail.contains("VERIFICATION"))
            return new FailureHelp(
                    "The phone's app check, usually Play Protect, blocked the installation.", null);
        if (status == PackageInstaller.STATUS_FAILURE_ABORTED)
            return new FailureHelp(CANCELLED, null);
        if (status == PackageInstaller.STATUS_FAILURE_STORAGE
                || detail.contains("INSUFFICIENT_STORAGE"))
            return new FailureHelp("Not installed: your phone's storage is full.", Fix.FREE_SPACE);
        if (detail.contains("UPDATE_INCOMPATIBLE")) return worker ? otherWorker() : oldCopy();
        if (detail.contains("VERSION_DOWNGRADE"))
            return worker
                    ? new FailureHelp(
                            "A newer build worker is already installed.", Fix.REINSTALL_WORKER)
                    : new FailureHelp(
                            "A newer version of this app is already installed.", Fix.BUILD_AGAIN);
        if (status == PackageInstaller.STATUS_FAILURE_BLOCKED)
            return new FailureHelp(
                    "The phone's security settings, such as Samsung's Auto Blocker, blocked the"
                            + " installation.",
                    null);
        if (status == PackageInstaller.STATUS_FAILURE_INCOMPATIBLE)
            return worker
                    ? new FailureHelp(
                            "This phone cannot run the build worker. It needs Android 12 or newer"
                                    + " on a 64-bit ARM phone.",
                            null)
                    : new FailureHelp("This phone cannot run the app.", Fix.ASK_BUILDER);
        if (status == PackageInstaller.STATUS_FAILURE_INVALID && !worker)
            return new FailureHelp("Android did not accept the app file.", Fix.BUILD_AGAIN);
        return new FailureHelp(
                "Installation failed." + (detail.isEmpty() ? "" : " " + sentence(detail)), null);
    }

    /** Why an installation could not even be handed to Android. */
    static FailureHelp installStart(Throwable failure) {
        if (StepRun.StorageFull.causedBy(failure))
            return install(PackageInstaller.STATUS_FAILURE_STORAGE, null, false);
        String message = failure.getMessage() == null ? "" : failure.getMessage();
        if (message.contains("after verification"))
            return new FailureHelp("The app file changed since it was built.", Fix.BUILD_AGAIN);
        return new FailureHelp(
                "Could not start installation: "
                        + (message.isEmpty()
                                ? failure.getClass().getSimpleName() + "."
                                : sentence(message)),
                null);
    }

    /** The build worker on the phone is signed with another key, so it is never used. */
    static FailureHelp otherWorker() {
        return new FailureHelp(
                "The build worker on this phone belongs to another copy of Smallwright.",
                Fix.REINSTALL_WORKER);
    }

    private static FailureHelp oldCopy() {
        return new FailureHelp(
                "An older copy of this app is on your phone, and Android cannot update it.",
                Fix.REMOVE_OLD_APP);
    }

    private static String compileError(JavaCompileFailure failure) {
        CompilerDiagnostics.Report report = failure.diagnostics;
        if (report == null || report.problems.isEmpty()) return ".";
        CompilerDiagnostics.Problem first = report.problems.get(0);
        String path = first.file < report.paths.size() ? report.paths.get(first.file) : "?";
        String name = EcjProblemNames.name(first.id);
        int more = report.problems.size() - 1;
        return " in "
                + path.substring(path.lastIndexOf('/') + 1)
                + " line "
                + first.line
                + ": "
                + (name == null ? "problem " + first.id : words(name))
                + (more > 0 ? ", and " + more + " more." : ".");
    }

    /** "UndefinedMethod" as "undefined method". */
    private static String words(String name) {
        return name.replaceAll("(?<=[a-z])(?=[A-Z])", " ").toLowerCase(Locale.ROOT);
    }

    private static String resourceError(String message) {
        String other = null;
        for (String line : message.split("\n")) {
            if (!line.contains("error: ")) continue;
            Matcher own = PROJECT_FILE_ERROR.matcher(line);
            if (!line.contains("/libraries/") && own.matches())
                return " in "
                        + own.group(1)
                        + " line "
                        + own.group(2)
                        + ": "
                        + sentence(own.group(3));
            if (other == null) other = line.substring(line.indexOf("error: ") + 7);
        }
        return other == null ? "." : ": " + sentence(other);
    }

    /** Text from a tool or Android, without private folders, cut to a length for the screen. */
    private static String sentence(String text) {
        String clean = PRIVATE_DIRECTORY.matcher(ContextFilter.redact(text)).replaceAll("").trim();
        if (clean.length() > MAX_DETAIL_CHARS) return clean.substring(0, MAX_DETAIL_CHARS) + "…";
        return clean.endsWith(".") ? clean : clean + ".";
    }
}
