package dev.smallwright.controller;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import com.android.apksig.SigningCertificateLineage;
import java.security.GeneralSecurityException;
import org.junit.BeforeClass;
import org.junit.Test;

public final class RecoveryInstalledAppTest {
    private static PortableSigningIdentity oldSigner;
    private static PortableSigningIdentity currentSigner;
    private static PortableSigningIdentity unrelatedSigner;

    @BeforeClass
    public static void signers() throws Exception {
        oldSigner = PortableSigningIdentity.create();
        currentSigner = PortableSigningIdentity.create();
        unrelatedSigner = PortableSigningIdentity.create();
    }

    @Test
    public void absentAndExactSignerAdvanceVersion() throws Exception {
        assertEquals(8, next(null, null, 0));
        assertEquals(8, next(null, certificate(currentSigner), 3));
        assertEquals(13, next(null, certificate(currentSigner), 12));
        assertEquals(
                13,
                RecoveryInstalledApp.nextVersionCode(
                        7, certificate(currentSigner), null, certificate(currentSigner), 12));
    }

    @Test
    public void earlierSignerRequiresInstalledDataCapability() throws Exception {
        byte[] permitted = lineage(true);
        byte[] forbidden = lineage(false);
        assertEquals(11, next(permitted, certificate(oldSigner), 10));
        assertThrows(
                GeneralSecurityException.class, () -> next(forbidden, certificate(oldSigner), 10));
    }

    @Test
    public void unrelatedOrInvalidCertificatesFailClosed() throws Exception {
        byte[] permitted = lineage(true);
        assertThrows(
                GeneralSecurityException.class,
                () -> next(permitted, certificate(unrelatedSigner), 8));
        assertThrows(
                GeneralSecurityException.class, () -> next(permitted, new byte[] {1, 2, 3}, 8));
        assertThrows(GeneralSecurityException.class, () -> next(permitted, new byte[0], 8));
        assertThrows(GeneralSecurityException.class, () -> next(permitted, null, 8));
        assertThrows(
                GeneralSecurityException.class,
                () -> next(permitted, certificate(currentSigner), 0));
    }

    @Test
    public void malformedOrWrongEndLineageFailsEvenWithExactSigner() throws Exception {
        byte[] current = certificate(currentSigner);
        assertThrows(
                GeneralSecurityException.class,
                () ->
                        RecoveryInstalledApp.nextVersionCode(
                                7, current, new byte[] {1, 2, 3}, current, 7));
        assertThrows(
                GeneralSecurityException.class,
                () ->
                        RecoveryInstalledApp.nextVersionCode(
                                7, certificate(unrelatedSigner), lineage(true), current, 7));
    }

    @Test
    public void unusableVersionNumbersFail() throws Exception {
        byte[] current = certificate(currentSigner);
        assertThrows(
                GeneralSecurityException.class,
                () -> RecoveryInstalledApp.nextVersionCode(0, current, null, null, 0));
        assertThrows(
                GeneralSecurityException.class,
                () ->
                        RecoveryInstalledApp.nextVersionCode(
                                Integer.MAX_VALUE - 1, current, null, null, 0));
        assertThrows(
                GeneralSecurityException.class,
                () ->
                        RecoveryInstalledApp.nextVersionCode(
                                1, current, null, current, Integer.MAX_VALUE - 1L));
        assertThrows(
                GeneralSecurityException.class,
                () ->
                        RecoveryInstalledApp.nextVersionCode(
                                1, current, null, current, Long.MAX_VALUE));
        assertThrows(
                GeneralSecurityException.class,
                () -> RecoveryInstalledApp.nextVersionCode(1, current, null, current, -1));
    }

    /** The next version for a backup made at version 7 with the current signer. */
    private static int next(byte[] lineage, byte[] installed, long version) throws Exception {
        return RecoveryInstalledApp.nextVersionCode(
                7, certificate(currentSigner), lineage, installed, version);
    }

    @Test
    public void onlyAnEarlierSignerWithInstalledDataCountsAsTheProjects() throws Exception {
        SigningCertificateLineage moved = SigningCertificateLineage.readFromBytes(lineage(true));
        assertTrue(ProjectSigner.isEarlierSigner(certificate(oldSigner), moved));
        assertFalse(ProjectSigner.isEarlierSigner(certificate(currentSigner), moved));
        assertFalse(ProjectSigner.isEarlierSigner(certificate(unrelatedSigner), moved));
        assertFalse(ProjectSigner.isEarlierSigner(certificate(oldSigner), null));
        assertFalse(
                ProjectSigner.isEarlierSigner(
                        certificate(oldSigner),
                        SigningCertificateLineage.readFromBytes(lineage(false))));
    }

    private static byte[] certificate(PortableSigningIdentity signer) throws Exception {
        return signer.certificate().getEncoded();
    }

    private static byte[] lineage(boolean installedData) throws Exception {
        SigningCertificateLineage.SignerConfig before =
                new SigningCertificateLineage.SignerConfig.Builder(
                                oldSigner.privateKey(), oldSigner.certificate())
                        .build();
        SigningCertificateLineage.SignerConfig after =
                new SigningCertificateLineage.SignerConfig.Builder(
                                currentSigner.privateKey(), currentSigner.certificate())
                        .build();
        return new SigningCertificateLineage.Builder(before, after)
                .setMinSdkVersion(28)
                .setOriginalCapabilities(
                        new SigningCertificateLineage.SignerCapabilities.Builder()
                                .setInstalledData(installedData)
                                .build())
                .build()
                .getBytes();
    }
}
