package dev.smallwright.controller;

import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertThrows;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import org.junit.Test;

/** The run's wait for Android's install prompt: the answer, an abandoned prompt, or Stop. */
public final class InstallWaitTest {
    private final BlockingQueue<AppLink.Installed> answer = new ArrayBlockingQueue<>(1);

    @Test
    public void theAnswerEndsTheWait() throws Exception {
        answer.offer(AppLink.Installed.DECLINED);
        assertSame(
                AppLink.Installed.DECLINED,
                RunInstall.await(answer, () -> false, () -> true, 300, 300));
    }

    @Test
    public void anInstallWaitsForTheBuilderToBeBackButNotForever() throws Exception {
        answer.offer(AppLink.Installed.DONE);
        int[] checks = {0};
        assertSame(
                AppLink.Installed.DONE,
                RunInstall.await(answer, () -> ++checks[0] == 3, () -> true, 300, 60_000));
        org.junit.Assert.assertEquals(3, checks[0]);
        answer.offer(AppLink.Installed.DONE);
        assertSame(
                AppLink.Installed.DONE,
                RunInstall.await(answer, () -> false, () -> true, 300, 300));
    }

    @Test
    public void onlyTheBuilderBackOnScreenCountsAsAnAbandonedPrompt() throws Exception {
        long started = System.nanoTime();
        assertSame(
                AppLink.Installed.UNANSWERED,
                RunInstall.await(
                        answer,
                        () -> System.nanoTime() - started > 1_000_000_000L,
                        () -> true,
                        300,
                        300));
        org.junit.Assert.assertTrue(System.nanoTime() - started > 1_000_000_000L);
    }

    @Test
    public void aBlockedInstallIsNotThePersonsNo() {
        int aborted = android.content.pm.PackageInstaller.STATUS_FAILURE_ABORTED;
        assertSame(
                AppLink.Installed.DECLINED,
                RunInstall.refused(aborted, "INSTALL_FAILED_ABORTED: User rejected permissions"));
        String blocked = RunInstall.refused(aborted, "INSTALL_FAILED_VERIFICATION_FAILURE").failure;
        org.junit.Assert.assertTrue(blocked, blocked.contains("Play Protect"));
    }

    @Test
    public void stopEndsTheWait() {
        assertThrows(
                IllegalStateException.class,
                () -> RunInstall.await(answer, () -> false, () -> false, 300, 300));
    }
}
