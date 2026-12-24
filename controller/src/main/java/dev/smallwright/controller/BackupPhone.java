package dev.smallwright.controller;

import android.content.Context;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import dev.smallwright.project.ProjectIdentity;

/** The Android side of backups: signing keys, installed apps and version numbers. */
final class BackupPhone implements BackupExport.Phone, BackupRestore.Phone {
    interface Discard {
        void discard(String projectId) throws Exception;
    }

    private final Context context;
    private final RunCoordinator runs;
    private final Discard discard;

    BackupPhone(Context context, RunCoordinator runs, Discard discard) {
        this.context = context.getApplicationContext();
        this.runs = runs;
        this.discard = discard;
    }

    @Override
    public BackupExport.Signer signer(ProjectIdentity project) throws Exception {
        PortableSignerStore.StoredIdentity stored =
                new ProjectSigner(project).portableIdentity(context);
        if (stored == null) throw new IllegalStateException("Project signer unavailable");
        return new BackupExport.Signer(stored.signer(), stored.publicLineage());
    }

    @Override
    public int lastVersion(ProjectIdentity project) {
        return Math.max(1, runs.nextVersionCode(project) - 1);
    }

    @Override
    public byte[] certificate(String projectId) throws Exception {
        return new ProjectSigner(projectId).currentCertificate(context);
    }

    @Override
    public void saveSigner(String projectId, PortableSigningIdentity identity, byte[] lineage)
            throws Exception {
        new ProjectSigner(projectId).savePortable(context, identity, lineage);
    }

    @Override
    public int nextVersion(ProjectBackup backup) throws Exception {
        PackageInfo installed;
        try {
            installed =
                    context.getPackageManager()
                            .getPackageInfo(
                                    ProjectIdentity.packageName(backup.projectId),
                                    PackageManager.GET_SIGNING_CERTIFICATES);
        } catch (PackageManager.NameNotFoundException absent) {
            return RecoveryInstalledApp.nextVersionCode(
                    backup.versionCode,
                    backup.signer.certificate().getEncoded(),
                    backup.lineage,
                    null,
                    0);
        }
        Signature[] current =
                installed.signingInfo == null
                        ? null
                        : installed.signingInfo.getApkContentsSigners();
        if (current == null || current.length != 1)
            throw new SecurityException("Installed app signer is unavailable");
        return RecoveryInstalledApp.nextVersionCode(
                backup.versionCode,
                backup.signer.certificate().getEncoded(),
                backup.lineage,
                current[0].toByteArray(),
                installed.getLongVersionCode());
    }

    @Override
    public int savedNextVersion(ProjectIdentity project) {
        return runs.savedNextVersion(project);
    }

    @Override
    public void raiseNextVersion(ProjectIdentity project, int next) {
        runs.raiseNextVersion(project, next);
    }

    @Override
    public boolean hasRuns(String projectId) {
        return new RunJournal(context, projectId).hasAnyAttempt();
    }

    @Override
    public void discard(String projectId) throws Exception {
        discard.discard(projectId);
    }
}
