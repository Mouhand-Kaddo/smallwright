package dev.smallwright.controller;

import dev.smallwright.project.ProjectIdentity;
import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.security.GeneralSecurityException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

final class BackupExport {
    interface Phone {
        Signer signer(ProjectIdentity project) throws Exception;

        int lastVersion(ProjectIdentity project) throws Exception;
    }

    record Signer(PortableSigningIdentity identity, byte[] lineage) {}

    interface Progress {
        void at(int number, int total);
    }

    record Result(List<ProjectIdentity> saved, List<ProjectIdentity> failed) {}

    private BackupExport() {}

    static Result write(
            List<ProjectIdentity> projects,
            Phone phone,
            File destination,
            char[] phrase,
            Progress progress)
            throws Exception {
        List<ProjectIdentity> saved = new ArrayList<>();
        List<ProjectIdentity> failed = new ArrayList<>();
        BackupArchive.Key key = BackupArchive.newKey(phrase);
        boolean complete = false;
        try {
            try (FileOutputStream file = new FileOutputStream(destination);
                    BufferedOutputStream buffered = new BufferedOutputStream(file)) {
                BackupArchive.Writer archive = new BackupArchive.Writer(buffered, key);
                for (ProjectIdentity project : projects) {
                    progress.at(saved.size() + failed.size() + 1, projects.size());
                    byte[] record;
                    try {
                        record = record(project, phone);
                    } catch (Exception unreadable) {
                        failed.add(project);
                        continue;
                    }
                    try {
                        archive.add(record);
                    } finally {
                        Arrays.fill(record, (byte) 0);
                    }
                    saved.add(project);
                }
                if (saved.isEmpty()) throw new IOException("No project could be backed up");
                archive.finish();
                file.getFD().sync();
            }
            check(destination, phrase, saved);
            complete = true;
            return new Result(List.copyOf(saved), List.copyOf(failed));
        } finally {
            key.erase();
            if (!complete) destination.delete();
        }
    }

    private static byte[] record(ProjectIdentity project, Phone phone) throws Exception {
        ProjectSourceStore source = new ProjectSourceStore(project);
        source.initialize();
        Signer signer = phone.signer(project);
        byte[] record =
                new ProjectBackup(
                                project.id(),
                                project.title(),
                                phone.lastVersion(project),
                                source.readRevision(source.revision()),
                                source.brief().read(),
                                signer.identity(),
                                signer.lineage())
                        .encode();
        if (record.length > BackupArchive.MAX_RECORD_BYTES) {
            Arrays.fill(record, (byte) 0);
            throw new IOException("Project is too large to back up");
        }
        return record;
    }

    private static void check(File file, char[] phrase, List<ProjectIdentity> expected)
            throws IOException, GeneralSecurityException {
        BackupArchive.Key key;
        try (FileInputStream input = new FileInputStream(file)) {
            key = BackupArchive.unlock(input, phrase);
        }
        try (BackupArchive.Reader archive =
                new BackupArchive.Reader(new BufferedInputStream(new FileInputStream(file)), key)) {
            for (ProjectIdentity project : expected) {
                byte[] record = archive.next();
                if (record == null) throw new IOException("Backup is missing a project");
                try {
                    if (!project.id().equals(ProjectBackup.decode(record).projectId))
                        throw new IOException("Backup holds another project");
                } finally {
                    Arrays.fill(record, (byte) 0);
                }
            }
            if (archive.next() != null) throw new IOException("Backup holds an extra project");
        } finally {
            key.erase();
        }
    }
}
