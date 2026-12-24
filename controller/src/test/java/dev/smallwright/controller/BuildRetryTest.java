package dev.smallwright.controller;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.fail;

import org.junit.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

public final class BuildRetryTest {
    private final List<Long> pauses = new ArrayList<>();
    private int attempts;

    /** Fails the first {@code times} attempts; a success returns null in place of an artifact. */
    private VerifiedArtifact run(Exception failure, int times) throws Exception {
        return BuildRetry.run(
                () -> {
                    if (attempts++ < times) throw failure;
                    return null;
                },
                () -> true,
                pauses::add);
    }

    private void endsWith(Exception failure, int times, int expectedAttempts) throws Exception {
        try {
            run(failure, times);
            fail("The failure should have ended the build");
        } catch (Exception thrown) {
            assertSame(failure, thrown);
        }
        assertEquals(expectedAttempts, attempts);
    }

    @Test
    public void aBusyWorkerIsWaitedFor() throws Exception {
        assertNull(run(new WorkerBusyFailure(), 3));
        assertEquals(4, attempts);
        assertEquals(3, pauses.size());
    }

    @Test
    public void aWorkerThatStaysBusyEndsTheBuild() throws Exception {
        endsWith(new WorkerBusyFailure(), 100, 21);
    }

    @Test
    public void aStalledOrLostWorkerIsTriedOnceMore() throws Exception {
        assertNull(run(new IOException("Worker is not connected"), 1));
        assertEquals(2, attempts);
        attempts = 0;
        endsWith(new IOException("Worker snapshot transfer timed out. Retry the build."), 100, 2);
    }

    @Test
    public void aFailureOfTheProjectIsNotRepeated() throws Exception {
        endsWith(new JavaCompileFailure(), 100, 1);
        assertEquals(List.of(), pauses);
    }

    @Test
    public void stopEndsTheWaiting() throws Exception {
        WorkerBusyFailure busy = new WorkerBusyFailure();
        boolean[] active = {true};
        try {
            BuildRetry.run(
                    () -> {
                        attempts++;
                        throw busy;
                    },
                    () -> active[0],
                    duration -> active[0] = false);
            fail("Stop should have ended the build");
        } catch (WorkerBusyFailure thrown) {
            assertSame(busy, thrown);
        }
        assertEquals(1, attempts);
    }
}
