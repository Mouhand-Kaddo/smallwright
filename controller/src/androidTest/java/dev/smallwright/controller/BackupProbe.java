package dev.smallwright.controller;

import android.content.Context;
import android.content.ContextWrapper;
import dev.smallwright.project.ProjectIdentity;
import dev.smallwright.project.ProjectRegistry;
import dev.smallwright.project.ProjectStore;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Backs up a disposable project on Android with its real Keystore-wrapped signer, deletes it and
 * its keys, and restores it from the encrypted file.
 */
final class BackupProbe {
    private BackupProbe() {}

    static String run(Context controller) throws Exception {
        File root = new File(controller.getNoBackupFilesDir(), "backup-probe");
        if (root.exists()) ProjectStore.deleteTree(root.toPath());
        if (!root.mkdirs()) throw new AssertionError("Probe directory unavailable");
        Context isolated =
                new ContextWrapper(controller) {
                    @Override
                    public Context getApplicationContext() {
                        return this;
                    }

                    @Override
                    public File getFilesDir() {
                        return root;
                    }

                    @Override
                    public File getNoBackupFilesDir() {
                        return root;
                    }
                };
        ProjectRegistry registry = new ProjectRegistry(new File(root, "projects"));
        ProjectIdentity project = registry.create("Backup probe");
        char[] phrase = "disposable backup phrase café".toCharArray();
        File file = new File(root, "probe.swbackup");
        BackupArchive.Key key = null;
        try {
            Phone phone = new Phone(isolated, registry);
            BackupExport.Result saved =
                    BackupExport.write(List.of(project), phone, file, phrase, (at, total) -> {});
            if (saved.saved().size() != 1) throw new AssertionError("Project was not backed up");
            byte[] certificate = new ProjectSigner(project).currentCertificate(isolated);
            Map<String, byte[]> source = new ProjectSourceStore(project).readRevision(0);

            registry.unpublish(project.id());
            phone.discard(project.id());
            if (new ProjectSigner(project).currentCertificate(isolated) != null)
                throw new AssertionError("Project key survived deletion");

            try (InputStream input = new FileInputStream(file)) {
                key = BackupArchive.unlock(input, phrase);
            }
            BackupRestore.Result restored = new BackupRestore(registry, phone).restore(file, key);
            if (restored.restored().size() != 1)
                throw new AssertionError("Project was not restored");
            Map<String, byte[]> after =
                    new ProjectSourceStore(registry.get(project.id())).readRevision(0);
            if (!Arrays.equals(certificate, new ProjectSigner(project).currentCertificate(isolated))
                    || !source.keySet().equals(after.keySet())
                    || phone.savedNextVersion(project) != 5)
                throw new AssertionError("Restored project differs");
            for (String path : source.keySet())
                if (!Arrays.equals(source.get(path), after.get(path)))
                    throw new AssertionError("Restored source differs");
            return "Backup: deleted project restored with its source, key and version\n";
        } finally {
            Arrays.fill(phrase, '\0');
            if (key != null) key.erase();
            ProjectSigner.deleteKeys(isolated, project.id());
            ProjectStore.deleteTree(root.toPath());
        }
    }

    private static final class Phone implements BackupExport.Phone, BackupRestore.Phone {
        private final Context context;
        private final ProjectRegistry registry;
        private final Map<String, Integer> versions = new HashMap<>();

        Phone(Context context, ProjectRegistry registry) {
            this.context = context;
            this.registry = registry;
        }

        @Override
        public BackupExport.Signer signer(ProjectIdentity project) throws Exception {
            PortableSignerStore.StoredIdentity stored =
                    new ProjectSigner(project).portableIdentity(context);
            return new BackupExport.Signer(stored.signer(), stored.publicLineage());
        }

        @Override
        public int lastVersion(ProjectIdentity project) {
            return 4;
        }

        @Override
        public byte[] certificate(String projectId) throws Exception {
            return new ProjectSigner(projectId).currentCertificate(context);
        }

        @Override
        public void saveSigner(String projectId, PortableSigningIdentity signer, byte[] lineage)
                throws Exception {
            new ProjectSigner(projectId).savePortable(context, signer, lineage);
        }

        @Override
        public int nextVersion(ProjectBackup backup) {
            return backup.versionCode + 1;
        }

        @Override
        public int savedNextVersion(ProjectIdentity project) {
            return versions.getOrDefault(project.id(), 1);
        }

        @Override
        public void raiseNextVersion(ProjectIdentity project, int next) {
            versions.put(project.id(), next);
        }

        @Override
        public boolean hasRuns(String projectId) {
            return false;
        }

        @Override
        public void discard(String projectId) throws Exception {
            ProjectSigner.deleteKeys(context, projectId);
            registry.purge(projectId);
        }
    }
}
