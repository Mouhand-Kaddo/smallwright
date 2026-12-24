package dev.smallwright.controller;

import static org.junit.Assert.assertEquals;

import dev.smallwright.controller.ui.AppRowState;
import org.junit.Test;

public final class AppsListTest {
    private static final SignedArtifactReceipt.Claim BUILT = new SignedArtifactReceipt.Claim(4, 7);

    @Test
    public void aBuildOfTheNewestVersionWaitsToBeInstalledUntilThatVersionIs() {
        assertEquals(AppRowState.INSTALL, AppsList.state(4, BUILT, null));
        assertEquals(AppRowState.INSTALL, AppsList.state(4, BUILT, 6L));
        assertEquals(AppRowState.INSTALLED, AppsList.state(4, BUILT, 7L));
    }

    @Test
    public void anOlderBuildSaysNothingAboutTheNewestVersion() {
        assertEquals(AppRowState.IDLE, AppsList.state(5, BUILT, 7L));
    }
}
