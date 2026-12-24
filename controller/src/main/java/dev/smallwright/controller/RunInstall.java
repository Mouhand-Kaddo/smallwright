package dev.smallwright.controller;
import android.annotation.SuppressLint;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageInstaller;
import android.os.Build;
import java.security.SecureRandom;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

/**
 * One install_app (ADR 0012): hands a verified app to Android's installer, opens Android's own
 * prompt and waits for the person's answer. Its status comes on an action of its own, so the
 * Install button's receiver never sees it.
 */
final class RunInstall {
    private static final String ACTION = "dev.smallwright.controller.RUN_INSTALL_STATUS.";
    private static final long UNANSWERED_MILLIS = 60_000;
    private static final long RETURN_MILLIS = 5_000;

    private RunInstall() {}

    @SuppressLint("UnspecifiedRegisterReceiverFlag") // API 31-32 lack receiver export flags.
    static AppLink.Installed install(
            Context context,
            String packageName,
            VerifiedArtifact apk,
            BooleanSupplier onScreen,
            BooleanSupplier active)
            throws Exception {
        apk.verifyPackage(context, packageName);
        byte[] random = new byte[16];
        new SecureRandom().nextBytes(random);
        String action = ACTION + AppLinkSources.hex(random);
        BlockingQueue<AppLink.Installed> answer = new ArrayBlockingQueue<>(1);
        BroadcastReceiver receiver =
                new BroadcastReceiver() {
                    @Override
                    public void onReceive(Context ignored, Intent intent) {
                        AppLink.Installed answered = answered(context, intent);
                        if (answered != null) answer.offer(answered);
                    }
                };
        IntentFilter filter = new IntentFilter(action);
        if (Build.VERSION.SDK_INT >= 33)
            context.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED);
        else context.registerReceiver(receiver, filter);
        try {
            InstallCoordinator.commit(
                    context,
                    packageName,
                    apk.length(),
                    apk::copyTo,
                    new Intent(action).setPackage(context.getPackageName()),
                    PendingIntent.FLAG_UPDATE_CURRENT);
            return await(answer, onScreen, active, UNANSWERED_MILLIS, RETURN_MILLIS);
        } finally {
            context.unregisterReceiver(receiver);
        }
    }

    /** Opens Android's prompt when it asks for the person, or returns how the install ended. */
    private static AppLink.Installed answered(Context context, Intent intent) {
        int status =
                intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
        if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            Intent prompt = intent.getParcelableExtra(Intent.EXTRA_INTENT);
            if (prompt == null) return AppLink.Installed.failed("Android sent no prompt.");
            try {
                context.startActivity(prompt.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                return null;
            } catch (RuntimeException unavailable) {
                return AppLink.Installed.failed("Android's prompt could not be opened.");
            }
        }
        if (status == PackageInstaller.STATUS_SUCCESS) return AppLink.Installed.DONE;
        String detail = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE);
        return refused(status, detail);
    }

    /** An aborted install is the person's no, unless Android's text says the phone blocked it. */
    static AppLink.Installed refused(int status, String detail) {
        FailureHelp help = FailureHelp.install(status, detail, false);
        return status == PackageInstaller.STATUS_FAILURE_ABORTED
                        && help.reason.equals(FailureHelp.CANCELLED)
                ? AppLink.Installed.DECLINED
                : AppLink.Installed.failed(help.reason);
    }

    /**
     * Waits for the person, for as long as Android's prompt covers the builder. The builder back on
     * screen for {@code unansweredMillis} without an answer means the prompt was left behind. After
     * an install it waits up to {@code returnMillis} for the builder to be back, so that a look can
     * follow. Stop throws; a prompt still open then is the person's to answer.
     */
    static AppLink.Installed await(
            BlockingQueue<AppLink.Installed> answer,
            BooleanSupplier onScreen,
            BooleanSupplier active,
            long unansweredMillis,
            long returnMillis)
            throws InterruptedException {
        AppLink.Installed installed = null;
        long since = System.nanoTime();
        while (true) {
            if (installed == null) installed = answer.poll(200, TimeUnit.MILLISECONDS);
            else Thread.sleep(200);
            if (!active.getAsBoolean()) throw new IllegalStateException("Run is no longer active");
            boolean back = onScreen.getAsBoolean();
            long waited = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - since);
            if (installed != null) {
                if (installed != AppLink.Installed.DONE || back) return installed;
                if (returnMillis <= 0) return installed;
                returnMillis -= 200;
            } else if (!back) {
                since = System.nanoTime();
            } else if (waited > unansweredMillis) {
                return AppLink.Installed.UNANSWERED;
            }
        }
    }
}
