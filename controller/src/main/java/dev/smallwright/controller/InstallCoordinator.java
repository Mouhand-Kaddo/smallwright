package dev.smallwright.controller;
import android.annotation.SuppressLint;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.IntentSender;
import android.content.pm.PackageInstaller;
import android.os.Build;
import android.os.FileUtils;
import dev.smallwright.controller.ui.Fix;
import dev.smallwright.project.ProjectIdentity;
import java.io.InputStream;
import java.io.OutputStream;

final class InstallCoordinator {
    interface Listener {
        /** What the status now says, and the tap that fixes a failure, or null. */
        void onInstallStatus(String status, Fix fix);

        /** The person let Android remove the app or, for {@code worker}, the build worker. */
        void onRemoved(boolean worker);
    }

    interface ApkWriter {
        void writeTo(OutputStream output) throws Exception;
    }

    private static final String ACTION_STATUS = "dev.smallwright.controller.INSTALL_STATUS";
    private static final String EXTRA_WORKER = "dev.smallwright.controller.INSTALLS_WORKER";
    private static final String EXTRA_REMOVAL = "dev.smallwright.controller.REMOVAL";
    private static final int REMOVE_APP_REQUEST = -1;
    private static final int REMOVE_WORKER_REQUEST = -2;
    private final Context context;
    private final Listener listener;
    private final BroadcastReceiver receiver =
            new BroadcastReceiver() {
                @Override
                public void onReceive(Context ignored, Intent intent) {
                    boolean worker = intent.getBooleanExtra(EXTRA_WORKER, false);
                    boolean removal = intent.getBooleanExtra(EXTRA_REMOVAL, false);
                    int status =
                            intent.getIntExtra(
                                    PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
                    if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
                        Intent confirmation = intent.getParcelableExtra(Intent.EXTRA_INTENT);
                        if (confirmation != null) {
                            confirmation.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                            context.startActivity(confirmation);
                            listener.onInstallStatus(
                                    removal
                                            ? "Android asks you to confirm."
                                            : "Installation needs your confirmation.",
                                    null);
                            return;
                        }
                    }
                    if (removal) {
                        if (status == PackageInstaller.STATUS_SUCCESS) listener.onRemoved(worker);
                        else
                            listener.onInstallStatus(
                                    "Nothing was removed.",
                                    worker ? Fix.REINSTALL_WORKER : Fix.REMOVE_OLD_APP);
                    } else if (status == PackageInstaller.STATUS_SUCCESS) {
                        listener.onInstallStatus("Installation completed.", null);
                    } else {
                        FailureHelp help =
                                FailureHelp.install(
                                        status,
                                        intent.getStringExtra(
                                                PackageInstaller.EXTRA_STATUS_MESSAGE),
                                        worker);
                        listener.onInstallStatus(help.reason, help.fix);
                    }
                }
            };

    InstallCoordinator(Context context, Listener listener) {
        this.context = context.getApplicationContext();
        this.listener = listener;
    }

    void install(VerifiedArtifact apk) throws Exception {
        install(apk, ProjectSourceStore.PACKAGE_NAME);
    }

    void install(VerifiedArtifact apk, ProjectIdentity identity) throws Exception {
        if (identity == null) throw new IllegalArgumentException("Missing installation project");
        install(apk, identity.packageName());
    }

    /** Installs or updates the build worker from the copy inside this app. */
    void installWorker() throws Exception {
        try (InputStream apk = context.getAssets().open(BuildWorker.BUNDLED_APK)) {
            commit(BuildWorker.SERVICE.getPackageName(), -1, output -> FileUtils.copy(apk, output));
        }
    }

    /** Asks Android to remove the project's app; the person confirms in Android's own prompt. */
    void removeApp(ProjectIdentity identity) {
        requireGenerated(identity.packageName());
        remove(identity.packageName(), false);
    }

    /** Asks Android to remove the build worker, which holds no projects. */
    void removeWorker() {
        remove(BuildWorker.SERVICE.getPackageName(), true);
    }

    private void remove(String packageName, boolean worker) {
        Intent status =
                new Intent(ACTION_STATUS)
                        .setPackage(context.getPackageName())
                        .putExtra(EXTRA_REMOVAL, true)
                        .putExtra(EXTRA_WORKER, worker);
        IntentSender sender =
                android.app.PendingIntent.getBroadcast(
                                context,
                                worker ? REMOVE_WORKER_REQUEST : REMOVE_APP_REQUEST,
                                status,
                                android.app.PendingIntent.FLAG_UPDATE_CURRENT
                                        | android.app.PendingIntent.FLAG_MUTABLE)
                        .getIntentSender();
        context.getPackageManager().getPackageInstaller().uninstall(packageName, sender);
    }

    private static void requireGenerated(String packageName) {
        if (!packageName.matches("dev\\.smallwright\\.generated\\.(?:counter|app[0-9a-f]{32})"))
            throw new IllegalArgumentException("Invalid generated package");
    }

    private void install(VerifiedArtifact apk, String packageName) throws Exception {
        requireGenerated(packageName);
        apk.verifyPackage(context, packageName);
        commit(packageName, apk.length(), apk::copyTo);
    }

    private void commit(String packageName, long length, ApkWriter apk) throws Exception {
        commit(
                context,
                packageName,
                length,
                apk,
                new Intent(ACTION_STATUS)
                        .setPackage(context.getPackageName())
                        .putExtra(
                                EXTRA_WORKER,
                                packageName.equals(BuildWorker.SERVICE.getPackageName())),
                android.app.PendingIntent.FLAG_UPDATE_CURRENT);
    }

    /**
     * Hands the APK to Android's installer, which always asks the person, and has it broadcast
     * {@code status}.
     */
    static void commit(
            Context context,
            String packageName,
            long length,
            ApkWriter apk,
            Intent status,
            int statusFlags)
            throws Exception {
        PackageInstaller installer = context.getPackageManager().getPackageInstaller();
        PackageInstaller.SessionParams params =
                new PackageInstaller.SessionParams(
                        PackageInstaller.SessionParams.MODE_FULL_INSTALL);
        params.setAppPackageName(packageName);
        if (Build.VERSION.SDK_INT >= 31) {
            params.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_REQUIRED);
        }
        int sessionId = installer.createSession(params);
        try (PackageInstaller.Session session = installer.openSession(sessionId)) {
            try (OutputStream output = session.openWrite("app.apk", 0, length)) {
                apk.writeTo(output);
                session.fsync(output);
            }
            int flags = statusFlags | android.app.PendingIntent.FLAG_MUTABLE;
            IntentSender sender =
                    android.app.PendingIntent.getBroadcast(context, sessionId, status, flags)
                            .getIntentSender();
            session.commit(sender);
        } catch (Exception failure) {
            try {
                installer.abandonSession(sessionId);
            } catch (RuntimeException cleanupFailure) {
                failure.addSuppressed(cleanupFailure);
            }
            throw failure;
        }
    }

    @SuppressLint("UnspecifiedRegisterReceiverFlag") // API 31-32 lack receiver export flags.
    void register() {
        IntentFilter filter = new IntentFilter(ACTION_STATUS);
        if (Build.VERSION.SDK_INT >= 33)
            context.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED);
        else context.registerReceiver(receiver, filter);
    }

    void unregister() {
        context.unregisterReceiver(receiver);
    }
}
