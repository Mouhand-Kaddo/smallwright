package dev.smallwright.controller;

import android.app.Activity;
import android.app.Instrumentation;
import dev.smallwright.controller.ui.Labels;
import dev.smallwright.project.ProjectIdentity;
import java.lang.reflect.Field;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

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

    static ProjectIdentity createProject(
            Instrumentation instrumentation, Activity activity, String title) throws Exception {
        Ui.openApps(instrumentation, activity);
        Ui.tap(instrumentation, activity, Labels.NEW_PROJECT);
        awaitProjectBinding(instrumentation, activity);
        return PhoneAlphaCounterProbe.mainValue(
                instrumentation,
                () -> {
                    ProjectIdentity opened = (ProjectIdentity) Ui.field(activity, "activeProject");
                    if (opened.isNamed())
                        throw new AssertionError("New app did not open an unnamed project");
                    ((MainActivity) activity).nameActiveProject(title);
                    ProjectIdentity named = (ProjectIdentity) Ui.field(activity, "activeProject");
                    if (!title.equals(named.title()))
                        throw new AssertionError("Fixture project was not named");
                    return named;
                });
    }
}
