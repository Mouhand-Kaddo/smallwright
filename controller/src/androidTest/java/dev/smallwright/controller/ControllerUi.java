package dev.smallwright.controller;

import android.app.Activity;
import android.app.Instrumentation;
import java.lang.reflect.Field;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * UI idleness alone does not wait for asynchronous project preparation. The probes work in the open
 * app's chat, so the wait ends there rather than on the list of apps the builder starts with.
 */
final class ControllerUi {
    static void awaitProjectBinding(Instrumentation instrumentation, Activity activity)
            throws Exception {
        Field pending = MainActivity.class.getDeclaredField("projectBindingInProgress");
        pending.setAccessible(true);
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(15);
        while (System.nanoTime() < deadline) {
            AtomicBoolean complete = new AtomicBoolean();
            instrumentation.runOnMainSync(
                    () -> {
                        try {
                            complete.set(!pending.getBoolean(activity));
                        } catch (IllegalAccessException failure) {
                            throw new AssertionError(failure);
                        }
                    });
            if (complete.get()) {
                instrumentation.runOnMainSync(
                        () -> {
                            try {
                                Ui.state(activity).setAppsOpen(false);
                            } catch (Exception failure) {
                                throw new AssertionError(failure);
                            }
                        });
                instrumentation.waitForIdleSync();
                return;
            }
            Thread.sleep(25);
        }
        throw new AssertionError("Controller did not finish project preparation");
    }
}
