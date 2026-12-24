package dev.smallwright.controller;

import android.content.Context;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import com.android.apksig.ApkSigner;
import com.android.apksig.ApkVerifier;
import com.android.apksig.SigningCertificateLineage;
import dev.smallwright.project.ProjectIdentity;
import java.io.File;
import java.math.BigInteger;
import java.security.KeyPairGenerator;
import java.security.KeyStore;
import java.security.MessageDigest;
import java.security.PrivateKey;
import java.security.cert.X509Certificate;
import java.util.Arrays;
import java.util.Collections;
import javax.security.auth.x500.X500Principal;

final class ProjectSigner {
    /** The project's app is installed, but signed with a key this project does not have. */
    static final class InstalledWithOtherKey extends SecurityException {
        InstalledWithOtherKey() {
            super("Installed app signer is incompatible with this project signer");
        }
    }

    private static final String ALIAS = "generated-counter-alpha";
    private static final String PROJECT_ID = "counter-alpha";
    private final String oldAlias;
    private final String projectId;
    private final String packageName;
    private final PortableSignerStore injectedPortableStore;

    ProjectSigner() {
        oldAlias = ALIAS;
        projectId = PROJECT_ID;
        packageName = ProjectSourceStore.PACKAGE_NAME;
        injectedPortableStore = null;
    }

    ProjectSigner(ProjectIdentity identity) {
        this(identity.id());
    }

    ProjectSigner(String id) {
        if (id == null || !id.matches("counter-alpha|app[0-9a-f]{32}")) {
            throw new IllegalArgumentException("Invalid project signer identity");
        }
        projectId = id;
        packageName = ProjectIdentity.packageName(id);
        oldAlias = keystoreAlias(projectId);
        injectedPortableStore = null;
    }

    /** Test-only injection uses a disposable alias and private test store. */
    ProjectSigner(String disposableOldAlias, PortableSignerStore disposableStore) {
        if (disposableOldAlias == null
                || !disposableOldAlias.startsWith("rotation-apk-old-")
                || disposableStore == null) {
            throw new IllegalArgumentException("Invalid disposable signer setup");
        }
        oldAlias = disposableOldAlias;
        projectId = PROJECT_ID;
        packageName = ProjectSourceStore.PACKAGE_NAME;
        injectedPortableStore = disposableStore;
    }

    /** The project's movable identity for a backup, activated first when it has none. */
    PortableSignerStore.StoredIdentity portableIdentity(Context context) throws Exception {
        if (loadPortable(context) == null) activatePortable(context);
        return portableStore(context).load();
    }

    /**
     * Explicit transition to a recoverable identity; no existing Keystore key is exported. A
     * project that never signed an app starts with the recoverable identity and has no lineage.
     */
    void activatePortable(Context context) throws Exception {
        if (loadPortable(context) != null) {
            throw new IllegalStateException("Portable project signer is already active");
        }
        KeyStore oldStore = keyStore();
        X509Certificate oldCertificate = (X509Certificate) oldStore.getCertificate(oldAlias);
        if (oldCertificate == null) {
            requireInstalledSigner(context, null);
            savePortable(context, PortableSigningIdentity.create(), null);
            return;
        }
        requireInstalledSigner(context, oldCertificate);
        PrivateKey oldKey = (PrivateKey) oldStore.getKey(oldAlias, null);
        if (oldKey == null) {
            throw new IllegalStateException("Original project signer unavailable");
        }
        PortableSigningIdentity portableIdentity = PortableSigningIdentity.create();
        SigningCertificateLineage.SignerConfig before =
                new SigningCertificateLineage.SignerConfig.Builder(oldKey, oldCertificate).build();
        SigningCertificateLineage.SignerConfig after =
                new SigningCertificateLineage.SignerConfig.Builder(
                                portableIdentity.privateKey(), portableIdentity.certificate())
                        .build();
        SigningCertificateLineage lineage =
                new SigningCertificateLineage.Builder(before, after)
                        .setMinSdkVersion(28)
                        .setOriginalCapabilities(
                                new SigningCertificateLineage.SignerCapabilities.Builder()
                                        .setInstalledData(true)
                                        .setRollback(false)
                                        .build())
                        .build();
        savePortable(context, portableIdentity, lineage.getBytes());
    }

    /**
     * The movable identity, or null when there is none. A wrapping key without an identity is an
     * activation or restore that was interrupted before the identity was saved, so nothing was
     * signed with it; the installed-app checks still refuse a signer that does not fit.
     */
    private PortableSignerStore.StoredIdentity loadPortable(Context context) throws Exception {
        try {
            return portableStore(context).load();
        } catch (PortableSignerStore.OrphanedWrappingKeyException interrupted) {
            return null;
        }
    }

    /** Saves the project's movable identity; refused when it already has one. */
    void savePortable(Context context, PortableSigningIdentity identity, byte[] lineage)
            throws Exception {
        PortableSignerStore store = portableStore(context);
        try {
            if (store.load() != null)
                throw new IllegalStateException("Portable project signer is already active");
        } catch (PortableSignerStore.OrphanedWrappingKeyException interrupted) {
            store.saveOverOrphanedKey(identity, lineage);
            return;
        }
        store.saveNew(identity, lineage);
    }

    VerifiedArtifact sign(Context context, File unsigned, File signed) throws Exception {
        PortableSignerStore.StoredIdentity portable = loadPortable(context);
        PrivateKey privateKey;
        X509Certificate certificate;
        SigningCertificateLineage lineage = null;
        if (portable != null) {
            privateKey = portable.signer().privateKey();
            certificate = portable.signer().certificate();
            byte[] bytes = portable.publicLineage();
            if (bytes.length != 0) lineage = SigningCertificateLineage.readFromBytes(bytes);
            requireCompatibleInstalledSigner(context, certificate, lineage);
        } else {
            KeyStore oldStore = keyStore();
            X509Certificate oldCertificate = (X509Certificate) oldStore.getCertificate(oldAlias);
            requireCompatibleInstalledSigner(context, oldCertificate, null);
            if (oldCertificate == null) createOldKey(oldAlias, projectId);
            privateKey = (PrivateKey) oldStore.getKey(oldAlias, null);
            certificate = (X509Certificate) oldStore.getCertificate(oldAlias);
        }
        if (privateKey == null || certificate == null) {
            throw new IllegalStateException("Project signer unavailable");
        }
        ApkSigner.SignerConfig config =
                new ApkSigner.SignerConfig.Builder(
                                projectId, privateKey, Collections.singletonList(certificate))
                        .build();
        ApkSigner.Builder builder =
                new ApkSigner.Builder(Collections.singletonList(config))
                        .setInputApk(unsigned)
                        .setOutputApk(signed)
                        .setV1SigningEnabled(lineage == null)
                        .setV2SigningEnabled(lineage == null)
                        .setV3SigningEnabled(true);
        if (lineage != null) {
            builder.setMinSdkVersion(31)
                    .setSigningCertificateLineage(lineage)
                    .setMinSdkVersionForRotation(28);
        }
        builder.build().sign();
        VerifiedArtifact artifact = VerifiedArtifact.capture(signed);
        ApkVerifier.Result verification = new ApkVerifier.Builder(signed).build().verify();
        if (!verification.isVerified()
                || verification.getSignerCertificates().size() != 1
                || !Arrays.equals(
                        verification.getSignerCertificates().get(0).getEncoded(),
                        certificate.getEncoded())
                || lineage != null && verification.getSigningCertificateLineage() == null) {
            throw new SecurityException("Signed APK verification failed");
        }
        artifact.verifyUnchanged();
        return artifact;
    }

    /**
     * The encoded certificate the project signs with now, or null before it has a signer. Creates
     * no key.
     */
    byte[] currentCertificate(Context context) throws Exception {
        PortableSignerStore.StoredIdentity portable = loadPortable(context);
        X509Certificate certificate =
                portable != null
                        ? portable.signer().certificate()
                        : (X509Certificate) keyStore().getCertificate(oldAlias);
        return certificate == null ? null : certificate.getEncoded();
    }

    /** Whether an installed app has this project's signer, now or before a backup moved it. */
    boolean signed(Context context, byte[] installedCertificate) throws Exception {
        byte[] current = currentCertificate(context);
        if (current == null) return false;
        if (Arrays.equals(current, installedCertificate)) return true;
        PortableSignerStore.StoredIdentity portable = loadPortable(context);
        if (portable == null || portable.publicLineage().length == 0) return false;
        return isEarlierSigner(
                installedCertificate,
                SigningCertificateLineage.readFromBytes(portable.publicLineage()));
    }

    /** Whether the lineage hands this earlier certificate's installed data to the current one. */
    static boolean isEarlierSigner(byte[] certificate, SigningCertificateLineage lineage)
            throws Exception {
        if (lineage == null) return false;
        for (X509Certificate earlier : lineage.getCertificatesInLineage())
            if (Arrays.equals(earlier.getEncoded(), certificate)
                    && !lineage.isCertificateLatestInLineage(earlier)
                    && lineage.getSignerCapabilities(earlier).hasInstalledData()) return true;
        return false;
    }

    /** Checks an existing APK against the project's current identity without creating a key. */
    String verifyExisting(Context context, File apk) throws Exception {
        PortableSignerStore.StoredIdentity portable = loadPortable(context);
        X509Certificate certificate;
        SigningCertificateLineage lineage = null;
        if (portable != null) {
            certificate = portable.signer().certificate();
            byte[] bytes = portable.publicLineage();
            if (bytes.length != 0) lineage = SigningCertificateLineage.readFromBytes(bytes);
        } else {
            certificate = (X509Certificate) keyStore().getCertificate(oldAlias);
        }
        if (certificate == null) throw new SecurityException("Project signer unavailable");
        ApkVerifier.Result verification = new ApkVerifier.Builder(apk).build().verify();
        if (!verification.isVerified() || verification.getSignerCertificates().size() != 1)
            throw new SecurityException("APK signer differs from project signer");
        X509Certificate signer = verification.getSignerCertificates().get(0);
        SigningCertificateLineage actual = verification.getSigningCertificateLineage();
        if (!Arrays.equals(signer.getEncoded(), certificate.getEncoded())) {
            // Built before a backup moved the project to its movable key.
            if (actual != null || !isEarlierSigner(signer.getEncoded(), lineage))
                throw new SecurityException("APK signer differs from project signer");
            certificate = signer;
            lineage = null;
        } else if (lineage == null && actual != null
                || lineage != null
                        && (actual == null
                                || !Arrays.equals(lineage.getBytes(), actual.getBytes())))
            throw new SecurityException("APK signing lineage differs from project lineage");
        requireCompatibleInstalledSigner(context, certificate, lineage);
        byte[] digest = MessageDigest.getInstance("SHA-256").digest(certificate.getEncoded());
        StringBuilder hex = new StringBuilder(64);
        for (byte value : digest) hex.append(String.format("%02x", value));
        return hex.toString();
    }

    /**
     * Deletes both signing keys of a generated project, so its installed app can no longer be
     * updated; repeating it is harmless.
     */
    static void deleteKeys(Context context, String projectId) throws Exception {
        if (projectId == null || !projectId.matches("app[0-9a-f]{32}"))
            throw new IllegalArgumentException("This signer cannot be deleted");
        new PortableSignerStore(context, projectId).delete();
        KeyStore store = keyStore();
        String alias = keystoreAlias(projectId);
        if (store.containsAlias(alias)) store.deleteEntry(alias);
    }

    private static String keystoreAlias(String projectId) {
        return "generated-" + projectId;
    }

    private PortableSignerStore portableStore(Context context) {
        return injectedPortableStore == null
                ? new PortableSignerStore(context, projectId)
                : injectedPortableStore;
    }

    private static KeyStore keyStore() throws Exception {
        KeyStore store = KeyStore.getInstance("AndroidKeyStore");
        store.load(null);
        return store;
    }

    private void requireInstalledSigner(Context context, X509Certificate oldCertificate)
            throws Exception {
        Signature current = installedSigner(context);
        if (current == null) return;
        if (oldCertificate == null
                || !Arrays.equals(oldCertificate.getEncoded(), current.toByteArray())) {
            throw new SecurityException(
                    "Installed app signer differs from the original project signer");
        }
    }

    private void requireCompatibleInstalledSigner(
            Context context, X509Certificate certificate, SigningCertificateLineage lineage)
            throws Exception {
        Signature current = installedSigner(context);
        if (current == null) return;
        if (certificate != null && Arrays.equals(certificate.getEncoded(), current.toByteArray())) {
            return;
        }
        if (isEarlierSigner(current.toByteArray(), lineage)) return;
        throw new InstalledWithOtherKey();
    }

    private Signature installedSigner(Context context) throws Exception {
        PackageInfo installed;
        try {
            installed =
                    context.getPackageManager()
                            .getPackageInfo(packageName, PackageManager.GET_SIGNING_CERTIFICATES);
        } catch (PackageManager.NameNotFoundException absent) {
            return null;
        }
        Signature[] current =
                installed.signingInfo == null
                        ? null
                        : installed.signingInfo.getApkContentsSigners();
        if (current == null || current.length != 1)
            throw new SecurityException("Installed app signer is unavailable");
        return current[0];
    }

    private static void createOldKey(String alias, String projectId) throws Exception {
        KeyPairGenerator generator =
                KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_RSA, "AndroidKeyStore");
        generator.initialize(
                new KeyGenParameterSpec.Builder(
                                alias, KeyProperties.PURPOSE_SIGN | KeyProperties.PURPOSE_VERIFY)
                        .setDigests(KeyProperties.DIGEST_SHA256, KeyProperties.DIGEST_SHA512)
                        .setSignaturePaddings(KeyProperties.SIGNATURE_PADDING_RSA_PKCS1)
                        .setCertificateSubject(
                                new X500Principal(
                                        "counter-alpha".equals(projectId)
                                                ? "CN=Smallwright Generated Counter"
                                                : "CN=Smallwright Generated App"))
                        .setCertificateSerialNumber(BigInteger.ONE)
                        .setCertificateNotBefore(new java.util.Date())
                        .setCertificateNotAfter(
                                new java.util.Date(System.currentTimeMillis() + 315360000000L))
                        .build());
        generator.generateKeyPair();
    }
}
