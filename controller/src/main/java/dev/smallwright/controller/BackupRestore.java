package dev.smallwright.controller;

import dev.smallwright.project.ProjectIdentity;
import dev.smallwright.project.ProjectRegistry;
import java.io.BufferedInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.security.GeneralSecurityException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

final class BackupRestore {
    interface Phone {
        byte[] certificate(String projectId) throws Exception;

        void saveSigner(String projectId, PortableSigningIdentity signer, byte[] lineage)
                throws Exception;

        int nextVersion(ProjectBackup backup) throws Exception;

        int savedNextVersion(ProjectIdentity project) throws Exception;

        void raiseNextVersion(ProjectIdentity project, int next) throws Exception;

        boolean hasRuns(String projectId) throws Exception;

        void discard(String projectId) throws Exception;
    }

    record Found(String projectId, String title, boolean here, boolean replaces) {}

    record Result(List<String> restored, List<String> kept, List<String> failed) {}

    private final ProjectRegistry registry;
    private final Phone phone;

    BackupRestore(ProjectRegistry registry, Phone phone) {
        this.registry = registry;
        this.phone = phone;
    }

    List<Found> inspect(File file, BackupArchive.Key key) throws Exception {
        List<Found> found = new ArrayList<>();
        Set<String> ids = new HashSet<>();
        each(
                file,
                key,
                backup -> {
                    if (!ids.add(backup.projectId))
                        throw new GeneralSecurityException("Backup lists a project twice");
                    boolean missing = missing(backup);
                    found.add(
                            new Found(
                                    backup.projectId,
                                    backup.title,
                                    !missing,
                                    missing && replacesWork(backup)));
                });
        if (found.isEmpty()) throw new GeneralSecurityException("Backup holds no projects");
        return found;
    }

    Result restore(File file, BackupArchive.Key key) throws Exception {
        List<Found> checked = inspect(file, key);
        List<String> restored = new ArrayList<>();
        List<String> kept = new ArrayList<>();
        List<String> failed = new ArrayList<>();
        Set<String> here = new HashSet<>();
        for (Found project : checked) if (project.here()) here.add(project.projectId());
        each(
                file,
                key,
                backup -> {
                    if (here.contains(backup.projectId)) {
                        kept.add(backup.title);
                        return;
                    }
                    try {
                        if (ProjectRegistry.isOriginal(backup.projectId)) restoreOriginal(backup);
                        else restoreListed(backup);
                        restored.add(backup.title);
                    } catch (Exception refused) {
                        failed.add(backup.title);
                    }
                });
        return new Result(restored, kept, failed);
    }

    private interface Each {
        void accept(ProjectBackup backup) throws Exception;
    }

    private static void each(File file, BackupArchive.Key key, Each action) throws Exception {
        try (BackupArchive.Reader archive =
                new BackupArchive.Reader(new BufferedInputStream(new FileInputStream(file)), key)) {
            byte[] record;
            while ((record = archive.next()) != null) {
                try {
                    action.accept(ProjectBackup.decode(record));
                } finally {
                    Arrays.fill(record, (byte) 0);
                }
            }
        }
    }

    private boolean missing(ProjectBackup backup) throws Exception {
        if (!ProjectRegistry.isOriginal(backup.projectId)) {
            for (ProjectIdentity project : registry.list())
                if (project.id().equals(backup.projectId)) return false;
            return true;
        }
        ProjectIdentity original = registry.ensureLegacyProject();
        ProjectSourceStore source = new ProjectSourceStore(original);
        source.initialize();
        boolean sameSource = same(source.readRevision(source.revision()), backup.files);
        byte[] certificate = phone.certificate(backup.projectId);
        if (certificate == null) return true;
        boolean sameSigner = Arrays.equals(certificate, backup.signer.certificate().getEncoded());
        if (sameSource && sameSigner && phone.savedNextVersion(original) >= backup.versionCode)
            return false;
        return (sameSource || source.isPristineDefaultSnapshot())
                && sameSigner
                && !phone.hasRuns(backup.projectId);
    }

    private boolean replacesWork(ProjectBackup backup) throws Exception {
        if (!ProjectRegistry.isOriginal(backup.projectId)) return false;
        ProjectSourceStore source = new ProjectSourceStore(registry.ensureLegacyProject());
        String brief = source.brief().read();
        return !brief.isEmpty() && !brief.equals(backup.brief)
                || !source.isPristineDefaultSnapshot()
                        && !same(source.readRevision(source.revision()), backup.files);
    }

    private void restoreOriginal(ProjectBackup backup) throws Exception {
        ProjectIdentity original = registry.ensureLegacyProject();
        ProjectSourceStore source = new ProjectSourceStore(original);
        int next = phone.nextVersion(backup);
        int revision = source.revision();
        Map<String, byte[]> current = source.readRevision(revision);
        if (!same(current, backup.files)) {
            Set<String> removed = new HashSet<>(current.keySet());
            removed.removeAll(backup.files.keySet());
            source.commit(revision, backup.files, removed);
        }
        if (backup.brief.isEmpty()) source.brief().clear();
        else source.brief().write(backup.brief);
        phone.raiseNextVersion(original, next);
        if (phone.certificate(backup.projectId) == null)
            phone.saveSigner(backup.projectId, backup.signer, backup.lineage);
    }

    private void restoreListed(ProjectBackup backup) throws Exception {
        int next = phone.nextVersion(backup);
        phone.discard(backup.projectId);
        ProjectIdentity project = registry.reserve(backup.projectId, backup.title);
        try {
            ProjectSourceStore source = new ProjectSourceStore(project);
            source.initialize(backup.files);
            if (!backup.brief.isEmpty()) source.brief().write(backup.brief);
            phone.saveSigner(backup.projectId, backup.signer, backup.lineage);
            phone.raiseNextVersion(project, next);
            registry.publish(project);
        } catch (Exception failure) {
            try {
                phone.discard(backup.projectId);
            } catch (Exception retriedOnNextLaunch) {
                failure.addSuppressed(retriedOnNextLaunch);
            }
            throw failure;
        }
    }

    private static boolean same(Map<String, byte[]> first, Map<String, byte[]> second) {
        if (!first.keySet().equals(second.keySet())) return false;
        for (Map.Entry<String, byte[]> file : first.entrySet())
            if (!Arrays.equals(file.getValue(), second.get(file.getKey()))) return false;
        return true;
    }
}
