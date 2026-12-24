package dev.smallwright.controller;

import android.content.pm.PackageInstaller;

import dev.smallwright.controller.ui.Labels;
import dev.smallwright.protocol.CompilerDiagnostics;
import dev.smallwright.security.ContextFilter;

import java.io.IOException;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Why a build or an installation failed, and what the person can do about it, in plain words. */
final class FailureHelp {
    private static final int MAX_DETAIL_CHARS = 300;
    private static final int MAX_COMPILE_ERRORS = 3;
    private static final String FIX_IN_CHAT =
            "Ask the builder in the chat to fix it, then build again.";
    private static final String BUILD_AGAIN = "Build again.";

    /** An AAPT2 error in one of the project's own files. */
    private static final Pattern PROJECT_FILE_ERROR =
            Pattern.compile("(?:.*/)?(res/[^\\s:]+|AndroidManifest\\.xml):(\\d+):.*?error: (.+)");

    private static final Pattern PRIVATE_DIRECTORY = Pattern.compile("/(?:data|storage)/\\S*/");

    /** What went wrong, in one or more sentences. */
    final String reason;

    /** What to do next. */
    final String fix;

    private FailureHelp(String reason, String fix) {
        this.reason = reason;
        this.fix = fix;
    }

    @Override
    public String toString() {
        return reason + " " + fix;
    }

    static FailureHelp build(Throwable failure) {
        if (StepRun.StorageFull.causedBy(failure))
            return new FailureHelp(
                    "Your phone's storage is full.",
                    "Free some space on the phone, then build again.");
        if (failure instanceof ProjectSigner.InstalledWithOtherKey)
            return new FailureHelp(
                    "The copy of this app on your phone was signed with a different key, so Android"
                            + " would refuse the update. This usually happens when Smallwright was"
                            + " reinstalled or its data was cleared after that copy was made.",
                    "Uninstall that copy, which deletes its saved data, then build again. To keep"
                            + " it, start a new project instead.");
        if (failure instanceof WorkerBusyFailure)
            return new FailureHelp(
                    "The build worker is still finishing another build.",
                    "Wait a little, then build again.");
        if (failure instanceof JavaCompileFailure)
            return new FailureHelp(
                    "The Java code has errors." + compileErrors((JavaCompileFailure) failure),
                    FIX_IN_CHAT);
        if (failure instanceof android.os.RemoteException) return workerStopped();
        String message = failure.getMessage() == null ? "" : failure.getMessage();
        if (failure instanceof StepRun.PlatformFilesMissing
                || message.contains("platform files are missing")
                || message.contains("platform files are not on this phone"))
            return new FailureHelp(
                    "The Android platform files are missing or damaged on this phone.",
                    "Download them with "
                            + Labels.GET_PLATFORM
                            + " in the menu, then build again.");
        if (message.equals("Worker is not connected"))
            return new FailureHelp(
                    "The build worker is not connected.",
                    "Close Smallwright and open it again, then build again.");
        if (message.contains("REQUEST_TIMEOUT")) return workerStopped();
        if (message.contains("timed out"))
            return new FailureHelp(
                    "The build took too long, which can happen when the phone is busy.",
                    "Close other apps, then build again.");
        if (message.startsWith("The project's libraries could not be prepared"))
            return new FailureHelp(
                    sentence(message),
                    message.contains("Could not reach")
                            ? "Check the phone's Internet connection, then build again."
                            : "Build again, or ask the builder in the chat to use another"
                                  + " library.");
        if (message.contains("size limit") || message.contains("invalid artifact size"))
            return new FailureHelp(
                    "The app or one of its files is too large. An app may be at most 32 MB.",
                    "Ask the builder in the chat to use smaller pictures or fewer libraries, then"
                            + " build again.");
        if (message.contains("Packaged AAPT2 failed"))
            return new FailureHelp(
                    "The app's screens, texts or manifest have an error" + resourceError(message),
                    FIX_IN_CHAT);
        if (message.startsWith("ERROR: Could not create"))
            return new FailureHelp(
                    "The build worker could not write its files. The phone may be low on storage.",
                    "Free some space on the phone, then build again.");
        if (message.equals("Stale project revision")
                || message.equals("Saved source revision changed")
                || message.equals("Project is busy"))
            return new FailureHelp(
                    "The project changed or was in use during the build.", BUILD_AGAIN);
        if (message.contains("Unauthorized build worker caller"))
            return new FailureHelp(
                    "The build worker does not recognize this copy of Smallwright.",
                    "Uninstall Smallwright Worker, open Smallwright again and tap "
                            + Labels.INSTALL_WORKER
                            + ".");
        if (failure instanceof ArtifactValidator.Refused)
            return new FailureHelp(
                    "The finished app was refused: " + sentence(message), FIX_IN_CHAT);
        if (message.startsWith("ERROR: "))
            return new FailureHelp(
                    "The build worker reported: " + sentence(message.substring(7)),
                    "Build again. If it fails the same way, ask the builder in the chat to fix"
                        + " it.");
        if (failure instanceof IOException && !message.isEmpty())
            return new FailureHelp(sentence(message), BUILD_AGAIN);
        return new FailureHelp(
                "Something unexpected went wrong (" + failure.getClass().getSimpleName() + ").",
                "Build again. If it keeps failing, report it on Smallwright's GitHub page with this"
                        + " message.");
    }

    /**
     * What an unsuccessful {@link PackageInstaller} status means. Android's own text is read first:
     * one public status covers several causes, and a blocked app arrives as an aborted install.
     */
    static String install(int status, String message, boolean worker) {
        String detail = message == null ? "" : message;
        String retry = worker ? "try again" : "tap " + Labels.INSTALL + " again";
        if (detail.contains("VERIFICATION"))
            return "Installation blocked: the phone's app check, usually Google Play Protect, did"
                    + " not allow it. To see why, "
                    + retry
                    + " and read what the check says; it may offer a way to continue.";
        if (status == PackageInstaller.STATUS_FAILURE_ABORTED) return "Installation cancelled.";
        if (detail.contains("VERSION_DOWNGRADE"))
            return worker
                    ? "Installation failed: a newer build worker is already on this phone. Update"
                            + " Smallwright, or uninstall Smallwright Worker and install it again."
                    : "Installation failed: a newer version of this app is already on this phone."
                            + " Build again to get a higher version, then install that.";
        if (status == PackageInstaller.STATUS_FAILURE_STORAGE
                || detail.contains("INSUFFICIENT_STORAGE"))
            return "Installation failed: the phone does not have enough free storage. Free some"
                    + " space, then "
                    + retry
                    + ".";
        if (detail.contains("UPDATE_INCOMPATIBLE"))
            return worker
                    ? "Installation failed: the installed build worker is signed with a different"
                            + " key. Uninstall Smallwright Worker, then come back here to install"
                            + " it."
                    : "Installation failed: the copy of this app on your phone was signed with a"
                            + " different key. Uninstall that copy, which deletes its saved data,"
                            + " then "
                            + retry
                            + ".";
        if (status == PackageInstaller.STATUS_FAILURE_CONFLICT)
            return "Installation failed: it conflicts with an app already on this phone."
                    + android(detail);
        if (status == PackageInstaller.STATUS_FAILURE_BLOCKED)
            return "Installation blocked by the phone. A work profile, parental controls or a"
                    + " security setting such as Samsung's Auto Blocker can do this. Allow it"
                    + " there, then "
                    + retry
                    + "."
                    + android(detail);
        if (status == PackageInstaller.STATUS_FAILURE_INCOMPATIBLE)
            return "Installation failed: this phone cannot run the app."
                    + (worker
                            ? " Smallwright needs Android 12 or newer on a 64-bit ARM phone."
                            : " A library in it may not support this phone; ask the builder in the"
                                    + " chat to replace it.")
                    + android(detail);
        if (status == PackageInstaller.STATUS_FAILURE_INVALID)
            return "Installation failed: Android could not accept the app file. "
                    + (worker
                            ? "Install Smallwright again from its download page."
                            : "Build again, then install the new version.")
                    + android(detail);
        return "Installation failed. To retry, " + retry + "." + android(detail);
    }

    /** Why an installation could not even be handed to Android. */
    static String installStart(Throwable failure) {
        if (StepRun.StorageFull.causedBy(failure))
            return "Could not start installation: your phone's storage is full. Free some space on"
                    + " the phone, then try again.";
        String message = failure.getMessage() == null ? "" : failure.getMessage();
        if (message.contains("after verification"))
            return "Could not start installation: the app file changed since it was built. Build"
                    + " again, then install the new version.";
        return "Could not start installation: "
                + (message.isEmpty() ? failure.getClass().getSimpleName() + "." : sentence(message))
                + " Close Smallwright, open it again and retry.";
    }

    private static FailureHelp workerStopped() {
        return new FailureHelp(
                "The build worker stopped before it finished. The phone may have run low on memory,"
                        + " or the build took longer than 10 minutes.",
                "Close other apps, then build again.");
    }

    private static String compileErrors(JavaCompileFailure failure) {
        CompilerDiagnostics.Report report = failure.diagnostics;
        if (report == null) return "";
        StringBuilder text = new StringBuilder();
        int shown = 0;
        for (CompilerDiagnostics.Problem problem : report.problems) {
            if (shown++ == MAX_COMPILE_ERRORS) break;
            String path = problem.file < report.paths.size() ? report.paths.get(problem.file) : "?";
            String name = EcjProblemNames.name(problem.id);
            text.append(' ')
                    .append(path.substring(path.lastIndexOf('/') + 1))
                    .append(" line ")
                    .append(problem.line)
                    .append(": ")
                    .append(name == null ? "problem " + problem.id : words(name))
                    .append('.');
        }
        int more = report.problems.size() - MAX_COMPILE_ERRORS;
        if (more > 0) text.append(" And ").append(more).append(" more.");
        return text.toString();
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

    private static String android(String detail) {
        return detail.isEmpty() ? "" : " Android said: " + sentence(detail);
    }

    /** Text from a tool or Android, without private folders, cut to a length for the screen. */
    private static String sentence(String text) {
        String clean = PRIVATE_DIRECTORY.matcher(ContextFilter.redact(text)).replaceAll("").trim();
        if (clean.length() > MAX_DETAIL_CHARS) return clean.substring(0, MAX_DETAIL_CHARS) + "…";
        return clean.endsWith(".") ? clean : clean + ".";
    }
}
