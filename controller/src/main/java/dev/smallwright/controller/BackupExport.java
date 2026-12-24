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

/** Writes every project into one encrypted backup file. */
final class BackupExport {
    /** The project facts that need Android. */
    interface Phone {
        /** The project's movable signing key, made now if it has none; future builds use it. */
        Signer signer(ProjectIdentity project) throws Exception;

        /** The highest version the project's app was built with, at least 1. */
        int lastVersion(ProjectIdentity project) throws Exception;
    }

    record Signer(PortableSigningIdentity identity, byte[] lineage) {}

    interface Progress {
        void at(int number, int total);
    }

    /** The projects in the file, and those left out because they could not be read or signed. */
    record Result(List<ProjectIdentity> saved, List<ProjectIdentity> failed) {}

    private BackupExport() {}

    /**
     * Writes and reads back the file. A project that fails is left out and reported, so one broken
     * project never keeps the others from being saved.
     */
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

    /** Opens the finished file with the phrase, as a restore would. */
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
