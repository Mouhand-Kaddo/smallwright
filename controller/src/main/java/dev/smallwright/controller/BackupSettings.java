package dev.smallwright.controller;

import android.app.AlertDialog;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.provider.DocumentsContract;
import android.text.Editable;
import android.text.InputType;
import android.util.Log;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.LinearLayout;
import androidx.activity.ComponentActivity;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import dev.smallwright.controller.ui.UiState;
import dev.smallwright.project.ProjectIdentity;
import dev.smallwright.project.ProjectRegistry;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.text.DateFormat;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.function.BooleanSupplier;

/**
 * The backup part of Settings: writes every project into one encrypted file where the person
 * chooses, and restores the projects in such a file that this phone does not have. The file is
 * encrypted in private storage first, so nothing readable reaches the chosen place.
 */
final class BackupSettings {
    /** What the screen that owns this must provide. */
    interface Host {
        /** Whether a backup or restore may start now. */
        boolean idle();

        /** Keeps other work from starting while a backup or restore runs. */
        void busy(boolean working);

        /** Shows the project list again after projects were added. */
        void projectsRestored();
    }

    private static final String SAVED_AT = "saved-at";
    private static final String SAVED_IDS = "saved-ids";
    private static final String TAG = "SmallwrightBackup";
    private static final long MAX_FILE_BYTES =
            (long) ProjectRegistry.MAX_PROJECTS * (BackupArchive.MAX_RECORD_BYTES + 64);

    private final ComponentActivity activity;
    private final UiState ui;
    private final ProjectRegistry registry;
    private final BackupPhone phone;
    private final ExecutorService tasks;
    private final Host host;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ActivityResultLauncher<String> chooseDestination;
    private final ActivityResultLauncher<String[]> chooseBackup;

    /** Must be made while the activity is being created, so it gets results after a restart. */
    BackupSettings(
            ComponentActivity activity,
            UiState ui,
            ProjectRegistry registry,
            BackupPhone phone,
            ExecutorService tasks,
            Host host) {
        this.activity = activity;
        this.ui = ui;
        this.registry = registry;
        this.phone = phone;
        this.tasks = tasks;
        this.host = host;
        chooseDestination =
                activity.registerForActivityResult(
                        new ActivityResultContracts.CreateDocument("application/octet-stream"),
                        this::save);
        chooseBackup =
                activity.registerForActivityResult(
                        new ActivityResultContracts.OpenDocument(), this::askToUnlock);
        ui.getBackUp().setOnClickListener(this::askToBackUp);
        ui.getRestoreBackup()
                .setOnClickListener(
                        () -> {
                            if (!host.idle()) return;
                            try {
                                chooseBackup.launch(new String[] {"*/*"});
                            } catch (RuntimeException unavailable) {
                                say("Android's file picker is unavailable.");
                            }
                        });
        ui.setOnShowBackup(this::showLast);
    }

    private void askToBackUp() {
        if (!host.idle()) return;
        EditText phrase = phraseInput("Backup phrase (12 characters or more)");
        EditText again = phraseInput("Repeat the phrase");
        askPhrase(
                "Back up all projects",
                "The file holds every project's saved source and the key that signs its app's"
                        + " updates, encrypted with this phrase. Anyone with both the file and the"
                        + " phrase can make updates to your apps. If you forget the phrase, the"
                        + " file cannot be opened.\n\n"
                        + "Chats, AI keys and data inside your apps are not included.",
                "Encrypt",
                () -> {
                    char[] first = read(phrase);
                    char[] second = read(again);
                    boolean same = Arrays.equals(first, second);
                    Arrays.fill(second, '\0');
                    if (!BackupArchive.usablePhrase(first)) {
                        Arrays.fill(first, '\0');
                        phrase.setError("Use 12 to 1024 characters");
                        return false;
                    }
                    if (!same) {
                        Arrays.fill(first, '\0');
                        again.setError("The phrases differ");
                        return false;
                    }
                    write(first);
                    return true;
                },
                phrase,
                again);
    }

    private void write(char[] phrase) {
        if (!host.idle()) {
            Arrays.fill(phrase, '\0');
            return;
        }
        start("Backing up…");
        run(
                () -> {
                    try {
                        File file = file("backup-export");
                        BackupExport.Result result =
                                BackupExport.write(
                                        registry.list(),
                                        phone,
                                        file,
                                        phrase,
                                        (number, total) ->
                                                say(
                                                        "Backing up project "
                                                                + number
                                                                + " of "
                                                                + total
                                                                + "…"));
                        remember("prepared", result.saved());
                        String left = names(titles(result.failed()));
                        main.post(
                                () -> {
                                    say(
                                            left.isEmpty()
                                                    ? "Choose where to keep the file."
                                                    : "Could not back up: "
                                                            + left
                                                            + ". Choose where to keep the file"
                                                            + " with the other projects.");
                                    try {
                                        chooseDestination.launch(
                                                "smallwright-backup-"
                                                        + LocalDate.now()
                                                        + ".swbackup");
                                    } catch (RuntimeException unavailable) {
                                        file.delete();
                                        finish("Android's file picker is unavailable.");
                                    }
                                });
                    } finally {
                        Arrays.fill(phrase, '\0');
                    }
                },
                "Could not make the backup. Check that the phone has free space, then try again.");
    }

    /** Runs also when Android restarted the screen while the file picker was open. */
    private void save(Uri destination) {
        File file = file("backup-export");
        if (destination == null) {
            file.delete();
            finish("No backup was saved.");
            return;
        }
        host.busy(true);
        run(
                () -> {
                    try {
                        try (OutputStream output =
                                activity.getContentResolver().openOutputStream(destination, "wt")) {
                            if (output == null) throw new IOException("Destination unavailable");
                            Files.copy(file.toPath(), output);
                        }
                        try (InputStream written = new FileInputStream(file);
                                InputStream kept =
                                        activity.getContentResolver()
                                                .openInputStream(destination)) {
                            if (kept == null
                                    || !MessageDigest.isEqual(digest(written), digest(kept)))
                                throw new IOException("Saved backup differs");
                        }
                    } catch (Exception failure) {
                        try {
                            DocumentsContract.deleteDocument(
                                    activity.getContentResolver(), destination);
                        } catch (Exception keptByItsProvider) {
                            failure.addSuppressed(keptByItsProvider);
                        }
                        throw failure;
                    } finally {
                        file.delete();
                    }
                    SharedPreferences saved = preferences();
                    Set<String> ids = saved.getStringSet("prepared", Set.of());
                    saved.edit()
                            .putStringSet(SAVED_IDS, new HashSet<>(ids))
                            .putLong(SAVED_AT, System.currentTimeMillis())
                            .remove("prepared")
                            .apply();
                    finish(
                            "Backup saved and checked. Keep the phrase somewhere else than the"
                                    + " file.");
                },
                "Could not save the backup there. Delete the file if one was left, then try"
                        + " again.");
    }

    private void askToUnlock(Uri document) {
        if (document == null) return;
        EditText input = phraseInput("Backup phrase");
        askPhrase(
                "Restore a backup",
                "You will see what is in the file before anything is restored.",
                "Open",
                () -> {
                    char[] phrase = read(input);
                    if (!BackupArchive.usablePhrase(phrase)) {
                        Arrays.fill(phrase, '\0');
                        input.setError("The phrase has 12 characters or more");
                        return false;
                    }
                    open(document, phrase);
                    return true;
                },
                input);
    }

    private void open(Uri document, char[] phrase) {
        if (!host.idle()) {
            Arrays.fill(phrase, '\0');
            say("Finish the current work, then restore the backup.");
            return;
        }
        start("Opening the backup…");
        run(
                () -> {
                    File file = file("backup-import");
                    BackupArchive.Key key = null;
                    boolean shown = false;
                    try {
                        copy(document, file);
                        try (InputStream input = new FileInputStream(file)) {
                            key = BackupArchive.unlock(input, phrase);
                        }
                        List<BackupRestore.Found> found =
                                new BackupRestore(registry, phone).inspect(file, key);
                        BackupArchive.Key opened = key;
                        main.post(() -> review(found, file, opened));
                        shown = true;
                    } catch (GeneralSecurityException refused) {
                        Log.w(TAG, "Backup refused", refused);
                        finish("Could not open the backup. Check the file and the phrase.");
                    } finally {
                        Arrays.fill(phrase, '\0');
                        if (!shown) {
                            if (key != null) key.erase();
                            file.delete();
                        }
                    }
                },
                "Could not read the backup file.");
    }

    private void review(List<BackupRestore.Found> found, File file, BackupArchive.Key key) {
        Runnable drop =
                () -> {
                    key.erase();
                    file.delete();
                };
        if (activity.isDestroyed() || activity.isFinishing()) {
            drop.run();
            return;
        }
        List<String> missing = new ArrayList<>();
        List<String> here = new ArrayList<>();
        String replaced = "";
        for (BackupRestore.Found project : found)
            (project.here() ? here : missing).add(project.title());
        for (BackupRestore.Found project : found)
            if (project.replaces())
                replaced =
                        "\n\n"
                                + project.title()
                                + " replaces the code in your first project, which never built an"
                                + " app.";
        if (missing.isEmpty()) {
            drop.run();
            finish("Nothing to restore: every project in this backup is already here.");
            return;
        }
        new AlertDialog.Builder(activity)
                .setTitle("Restore these projects?")
                .setMessage(
                        String.join("\n", missing)
                                + replaced
                                + (here.isEmpty()
                                        ? ""
                                        : "\n\nStays as it is on this phone: " + names(here) + ".")
                                + "\n\nOnly restore a backup you made yourself.")
                .setNegativeButton("Cancel", (dialog, which) -> dialog.cancel())
                .setOnCancelListener(
                        dialog -> {
                            drop.run();
                            finish("Nothing was restored.");
                        })
                .setPositiveButton("Restore", (dialog, which) -> restore(file, key, drop))
                .show();
    }

    private void restore(File file, BackupArchive.Key key, Runnable drop) {
        say("Restoring…");
        run(
                () -> {
                    BackupRestore.Result result;
                    try {
                        result = new BackupRestore(registry, phone).restore(file, key);
                    } finally {
                        drop.run();
                    }
                    String message =
                            (result.restored().isEmpty()
                                            ? "No project was restored."
                                            : "Restored: " + names(result.restored()) + ".")
                                    + (result.failed().isEmpty()
                                            ? ""
                                            : " Could not restore: "
                                                    + names(result.failed())
                                                    + ".");
                    finish(message);
                    main.post(
                            () -> {
                                if (!activity.isDestroyed()) host.projectsRestored();
                            });
                },
                "Could not restore the backup. Projects that were restored are in your list of apps.");
    }

    /** Tells when the last backup was made and which projects it does not hold. */
    private void showLast() {
        SharedPreferences saved = preferences();
        long at = saved.getLong(SAVED_AT, 0);
        String date =
                at == 0 ? null : DateFormat.getDateInstance(DateFormat.MEDIUM).format(new Date(at));
        try {
            ui.setBackupLast(
                    lastBackup(date, saved.getStringSet(SAVED_IDS, Set.of()), registry.list()));
        } catch (IOException | RuntimeException unreadable) {
            ui.setBackupLast("");
        }
    }

    /** {@code date} is null before the first backup. */
    static String lastBackup(String date, Set<String> ids, List<ProjectIdentity> projects) {
        if (date == null)
            return "No backup yet. If this app's data is lost, the apps you made can no longer be"
                    + " updated.";
        List<String> missing = new ArrayList<>();
        for (ProjectIdentity project : projects)
            if (!ids.contains(project.id())) missing.add(project.title());
        return "Last backup: "
                + date
                + "."
                + (missing.isEmpty() ? "" : " Not in it: " + names(missing) + ".");
    }

    private interface Work {
        void run() throws Exception;
    }

    private void run(Work work, String failed) {
        Runnable task =
                () -> {
                    try {
                        work.run();
                    } catch (Exception failure) {
                        Log.w(TAG, failed, failure);
                        finish(failed);
                    }
                };
        try {
            tasks.execute(task);
        } catch (RuntimeException unavailable) {
            finish(failed);
        }
    }

    private void start(String message) {
        host.busy(true);
        say(message);
    }

    private void finish(String message) {
        main.post(
                () -> {
                    ui.setBackupResult(message);
                    showLast();
                    if (!activity.isDestroyed()) host.busy(false);
                });
    }

    private void say(String message) {
        main.post(() -> ui.setBackupResult(message));
    }

    private void askPhrase(
            String title,
            String message,
            String action,
            BooleanSupplier accept,
            EditText... inputs) {
        LinearLayout fields = new LinearLayout(activity);
        fields.setOrientation(LinearLayout.VERTICAL);
        for (EditText input : inputs) fields.addView(input);
        AlertDialog dialog =
                new AlertDialog.Builder(activity)
                        .setTitle(title)
                        .setMessage(message)
                        .setView(fields)
                        .setNegativeButton("Cancel", null)
                        .setPositiveButton(action, null)
                        .create();
        dialog.setOnDismissListener(
                dismissed -> {
                    for (EditText input : inputs) input.setText("");
                });
        dialog.show();
        // Set after showing, so a phrase that does not fit keeps the dialog open.
        dialog.getButton(AlertDialog.BUTTON_POSITIVE)
                .setOnClickListener(
                        button -> {
                            if (accept.getAsBoolean()) dialog.dismiss();
                        });
    }

    private EditText phraseInput(String hint) {
        EditText input = new EditText(activity);
        input.setHint(hint);
        input.setSingleLine(true);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        input.setImeOptions(EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
        input.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        input.setSaveEnabled(false);
        return input;
    }

    private static char[] read(EditText input) {
        Editable value = input.getText();
        char[] characters = new char[value.length()];
        value.getChars(0, value.length(), characters, 0);
        return characters;
    }

    private void copy(Uri document, File file) throws IOException {
        try (InputStream input = activity.getContentResolver().openInputStream(document);
                OutputStream output = new FileOutputStream(file)) {
            if (input == null) throw new IOException("Backup file unavailable");
            byte[] buffer = new byte[64 * 1024];
            long total = 0;
            int count;
            while ((count = input.read(buffer)) != -1) {
                total += count;
                if (total > MAX_FILE_BYTES) throw new IOException("Backup file is too large");
                output.write(buffer, 0, count);
            }
        }
    }

    private static byte[] digest(InputStream input) throws IOException, GeneralSecurityException {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        byte[] buffer = new byte[64 * 1024];
        int count;
        while ((count = input.read(buffer)) != -1) digest.update(buffer, 0, count);
        return digest.digest();
    }

    private void remember(String name, List<ProjectIdentity> projects) {
        Set<String> ids = new HashSet<>();
        for (ProjectIdentity project : projects) ids.add(project.id());
        preferences().edit().putStringSet(name, ids).apply();
    }

    private SharedPreferences preferences() {
        return activity.getSharedPreferences("backup", ComponentActivity.MODE_PRIVATE);
    }

    private File file(String name) {
        return new File(activity.getNoBackupFilesDir(), name + ".swbackup");
    }

    private static List<String> titles(List<ProjectIdentity> projects) {
        List<String> titles = new ArrayList<>();
        for (ProjectIdentity project : projects) titles.add(project.title());
        return titles;
    }

    private static String names(List<String> titles) {
        return String.join(", ", titles);
    }
}
