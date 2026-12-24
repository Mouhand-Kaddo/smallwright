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

final class RunInstall {
    private static final String ACTION = "dev.smallwright.controller.RUN_INSTALL_STATUS.";
    private static final long UNANSWERED_MILLIS = 60_000;
    private static final long RETURN_MILLIS = 5_000;

    private RunInstall() {}

    @SuppressLint("UnspecifiedRegisterReceiverFlag")
    static AppLink.Installed install(
            Context context,
            String packageName,
            VerifiedArtifact apk,
            BooleanSupplier builderInFront,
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
            return await(answer, builderInFront, active, UNANSWERED_MILLIS, RETURN_MILLIS);
        } finally {
            context.unregisterReceiver(receiver);
        }
    }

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

    static AppLink.Installed refused(int status, String detail) {
        FailureHelp help = FailureHelp.install(status, detail, false);
        return status == PackageInstaller.STATUS_FAILURE_ABORTED
                        && help.reason.equals(FailureHelp.CANCELLED)
                ? AppLink.Installed.DECLINED
                : AppLink.Installed.failed(help.reason);
    }

    static AppLink.Installed await(
            BlockingQueue<AppLink.Installed> answer,
            BooleanSupplier builderInFront,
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
            boolean back = builderInFront.getAsBoolean();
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
