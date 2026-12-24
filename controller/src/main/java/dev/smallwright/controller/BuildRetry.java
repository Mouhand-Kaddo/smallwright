package dev.smallwright.controller;

import java.util.function.BooleanSupplier;

/** Repeats a build by itself when the build worker, not the project, was the problem. */
final class BuildRetry {
    interface Attempt {
        VerifiedArtifact build() throws Exception;
    }

    interface Pause {
        void millis(long duration) throws InterruptedException;
    }

    private static final int BUSY_RETRIES = 20;
    private static final long BUSY_PAUSE_MILLIS = 500;

    /** Android restarts a worker that died; this leaves it time to connect again. */
    private static final long RESTART_PAUSE_MILLIS = 2_000;

    private BuildRetry() {}

    /**
     * A busy worker is waited for, up to 10 seconds; a stopped or stalled one is tried once more.
     */
    static VerifiedArtifact run(Attempt attempt, BooleanSupplier active, Pause pause)
            throws Exception {
        int busy = 0;
        boolean restarted = false;
        while (true) {
            Exception failure;
            long wait;
            try {
                return attempt.build();
            } catch (Exception thrown) {
                failure = thrown;
            }
            if (failure instanceof WorkerBusyFailure && busy++ < BUSY_RETRIES)
                wait = BUSY_PAUSE_MILLIS;
            else if (!restarted && FailureHelp.workerStumbled(failure)) {
                restarted = true;
                wait = RESTART_PAUSE_MILLIS;
            } else throw failure;
            if (!active.getAsBoolean()) throw failure;
            pause.millis(wait);
            if (!active.getAsBoolean()) throw failure;
        }
    }
}
