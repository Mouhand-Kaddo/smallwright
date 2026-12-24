package dev.smallwright.controller;

import android.app.Activity;
import android.content.ClipData;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import dev.smallwright.agent.LookStep;
import java.io.InputStream;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

public final class LookActivity extends Activity {
    private static final String EXTRA_PACKAGE = "dev.smallwright.controller.extra.LOOK_PACKAGE";
    private static final String EXTRA_TARGET = "dev.smallwright.controller.extra.LOOK_TARGET";
    private static final String EXTRA_NONCE = "dev.smallwright.controller.extra.LOOK_NONCE";
    private static final int REQUEST = 1;
    private static final Map<String, BlockingQueue<AppLink.Reply>> WAITING =
            new ConcurrentHashMap<>();
    private static final Map<String, LookActivity> OPEN = new ConcurrentHashMap<>();
    private static final java.util.Set<String> STARTED = ConcurrentHashMap.newKeySet();
    private static final long START_MILLIS = 5000;
    private static final long LOOK_MILLIS = 150000;
    private String nonce;
    private String packageName;

    static AppLink.Reply look(
            Context context,
            String packageName,
            String activity,
            List<LookStep> steps,
            String theme,
            BooleanSupplier active)
            throws Exception {
        byte[] random = new byte[16];
        new SecureRandom().nextBytes(random);
        String nonce = AppLinkSources.hex(random);
        BlockingQueue<AppLink.Reply> reply = new ArrayBlockingQueue<>(1);
        WAITING.put(nonce, reply);
        try {
            context.startActivity(
                    new Intent(context, LookActivity.class)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            .putExtra(EXTRA_PACKAGE, packageName)
                            .putExtra(EXTRA_TARGET, activity)
                            .putExtra(AppLinkSources.EXTRA_STEPS, LookStep.toJson(steps))
                            .putExtra(AppLinkSources.EXTRA_THEME, theme)
                            .putExtra(EXTRA_NONCE, nonce));
            return await(
                    reply,
                    () -> STARTED.contains(nonce),
                    active,
                    START_MILLIS,
                    LOOK_MILLIS,
                    () -> new Handler(Looper.getMainLooper()).post(() -> close(nonce)));
        } finally {
            WAITING.remove(nonce);
            STARTED.remove(nonce);
        }
    }

    static AppLink.Reply await(
            BlockingQueue<AppLink.Reply> reply,
            BooleanSupplier started,
            BooleanSupplier active,
            long startMillis,
            long lookMillis,
            Runnable close)
            throws InterruptedException {
        long asked = System.nanoTime();
        Long startedAt = null;
        while (true) {
            AppLink.Reply answered = reply.poll(200, TimeUnit.MILLISECONDS);
            if (answered != null) return answered;
            long now = System.nanoTime();
            if (!started.getAsBoolean()) {
                if (now - asked > TimeUnit.MILLISECONDS.toNanos(startMillis))
                    return AppLink.Reply.failed(AppLink.Reply.NOT_OPENED);
            } else if (startedAt == null) {
                startedAt = now;
            } else if (now - startedAt > TimeUnit.MILLISECONDS.toNanos(lookMillis)) {
                close.run();
                return AppLink.Reply.failed(AppLink.Reply.NOT_COPIED);
            }
            if (!active.getAsBoolean()) {
                close.run();
                throw new IllegalStateException("Run is no longer active");
            }
        }
    }

    private static void close(String nonce) {
        LookActivity open = OPEN.get(nonce);
        if (open == null) return;
        open.finishActivity(REQUEST);
        open.startActivity(
                new Intent(open, MainActivity.class)
                        .addFlags(
                                Intent.FLAG_ACTIVITY_NEW_TASK
                                        | Intent.FLAG_ACTIVITY_CLEAR_TOP
                                        | Intent.FLAG_ACTIVITY_SINGLE_TOP));
        open.finish();
    }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        nonce = getIntent().getStringExtra(EXTRA_NONCE);
        packageName = getIntent().getStringExtra(EXTRA_PACKAGE);
        String target = getIntent().getStringExtra(EXTRA_TARGET);
        if (state != null
                || nonce == null
                || packageName == null
                || target == null
                || !WAITING.containsKey(nonce)) {
            deliver(AppLink.Reply.failed(AppLink.Reply.NOT_ANSWERED));
            return;
        }
        STARTED.add(nonce);
        OPEN.put(nonce, this);
        try {
            startActivityForResult(
                    new Intent()
                            .setClassName(
                                    packageName,
                                    AppLinkSources.component(packageName, AppLinkSources.LOOK))
                            .putExtra(AppLinkSources.EXTRA_ACTIVITY, target)
                            .putExtra(
                                    AppLinkSources.EXTRA_STEPS,
                                    getIntent().getStringExtra(AppLinkSources.EXTRA_STEPS))
                            .putExtra(
                                    AppLinkSources.EXTRA_THEME,
                                    getIntent().getStringExtra(AppLinkSources.EXTRA_THEME)),
                    REQUEST);
        } catch (RuntimeException unavailable) {
            deliver(AppLink.Reply.failed(AppLink.Reply.NOT_ANSWERED));
        }
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request != REQUEST) return;
        if (result != RESULT_OK || data == null || !data.hasExtra(AppLinkSources.EXTRA_DONE)) {
            deliver(AppLink.Reply.failed(failure(result)));
            return;
        }
        int done = data.getIntExtra(AppLinkSources.EXTRA_DONE, 0);
        String problem = data.getStringExtra(AppLinkSources.EXTRA_PROBLEM);
        byte[] crash = data.getByteArrayExtra(AppLinkSources.EXTRA_REPORT);
        List<Uri> pictures = pictures(data.getClipData());
        Thread reader =
                new Thread(
                        () -> {
                            AppLink.Reply read;
                            try {
                                List<byte[]> pngs = new ArrayList<>();
                                for (Uri picture : pictures)
                                    try (InputStream input =
                                            getContentResolver().openInputStream(picture)) {
                                        pngs.add(AppLinkRules.readBounded(input));
                                    }
                                read = AppLink.Reply.used(pngs, done, problem, crash);
                            } catch (Exception unreadable) {
                                read = AppLink.Reply.failed(AppLink.Reply.NOT_COPIED);
                            }
                            AppLink.Reply answer = read;
                            runOnUiThread(() -> deliver(answer));
                        },
                        "look-reader");
        reader.setDaemon(true);
        reader.start();
    }

    private List<Uri> pictures(ClipData shown) {
        List<Uri> pictures = new ArrayList<>();
        if (shown == null) return pictures;
        for (int i = 0; i < Math.min(shown.getItemCount(), AppLinkRules.MAX_PICTURES); i++) {
            Uri picture = shown.getItemAt(i).getUri();
            if (picture != null
                    && AppLinkRules.isLookUri(
                            picture.getScheme(),
                            picture.getAuthority(),
                            picture.getPath(),
                            picture.getQuery(),
                            packageName)) pictures.add(picture);
        }
        return pictures;
    }

    private static int failure(int result) {
        if (result == RESULT_FIRST_USER) return AppLink.Reply.NO_ACTIVITY;
        if (result == RESULT_FIRST_USER + 1) return AppLink.Reply.CLOSED;
        if (result == RESULT_FIRST_USER + 2) return AppLink.Reply.NOT_COPIED;
        return AppLink.Reply.NOT_ANSWERED;
    }

    private void deliver(AppLink.Reply reply) {
        if (nonce != null) {
            BlockingQueue<AppLink.Reply> waiting = WAITING.get(nonce);
            if (waiting != null) waiting.offer(reply);
            OPEN.remove(nonce, this);
        }
        if (!isFinishing()) finish();
    }

    @Override
    protected void onDestroy() {
        if (nonce != null && OPEN.remove(nonce, this)) {
            BlockingQueue<AppLink.Reply> waiting = WAITING.get(nonce);
            if (waiting != null) waiting.offer(AppLink.Reply.failed(AppLink.Reply.CLOSED));
        }
        super.onDestroy();
    }
}
