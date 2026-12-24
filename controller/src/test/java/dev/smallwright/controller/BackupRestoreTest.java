package dev.smallwright.controller;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import dev.smallwright.project.ProjectIdentity;
import dev.smallwright.project.ProjectRegistry;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

/** Backs projects up on one phone and restores them on another, or on the same one when wiped. */
public final class BackupRestoreTest {
    private static final char[] PHRASE = "disposable backup phrase 42".toCharArray();
    private static final String ORIGINAL = "counter-alpha";

    @Rule public TemporaryFolder temp = new TemporaryFolder();
    private FakePhone old;
    private ProjectIdentity notes;
    private ProjectIdentity water;
    private File file;

    @Before
    public void projects() throws Exception {
        old = new FakePhone(temp.newFolder("old"));
        old.registry.ensureLegacyProject();
        notes = old.registry.create("Notes");
        water = old.registry.create("Water tracker");
        ProjectSourceStore source = new ProjectSourceStore(notes);
        source.initialize();
        source.commit(
                0,
                Map.of(
                        source.mainPath(),
                        bytes("package x; // edited ملاحظات"),
                        "assets/data.bin",
                        new byte[] {0, -1, 7}),
                Set.of("res/layout/empty.xml"));
        source.brief().write("Plain notes, no ads");
        old.versions.put(notes.id(), 9);
        file = new File(temp.getRoot(), "all.swbackup");
    }

    @Test
    public void everyProjectReturnsWithItsSourceKeyAndVersion() throws Exception {
        BackupExport.Result saved = backUp(old);
        assertEquals(3, saved.saved().size());
        assertTrue(saved.failed().isEmpty());
        FakePhone fresh = new FakePhone(temp.newFolder("new"));

        BackupRestore.Result result = restore(fresh);

        assertEquals(3, result.restored().size());
        assertTrue(result.failed().isEmpty());
        ProjectIdentity restored = fresh.registry.get(notes.id());
        assertEquals("Notes", restored.title());
        assertEquals(notes.packageName(), restored.packageName());
        ProjectSourceStore source = new ProjectSourceStore(restored);
        assertSameFiles(new ProjectSourceStore(notes).readRevision(1), source.readRevision(0));
        assertEquals("Plain notes, no ads", source.brief().read());
        assertArrayEquals(old.certificate(notes.id()), fresh.certificate(notes.id()));
        assertEquals(9, fresh.savedNextVersion(restored));
        assertEquals("Water tracker", fresh.registry.get(water.id()).title());
    }

    @Test
    public void projectsAlreadyHereAreNeverChanged() throws Exception {
        backUp(old);
        ProjectSourceStore source = new ProjectSourceStore(notes);
        source.commit(1, Map.of(source.mainPath(), bytes("newer")), Set.of());

        BackupRestore.Result result = restore(old);

        assertTrue(result.restored().isEmpty());
        assertEquals(3, result.kept().size());
        assertEquals("newer", source.readSource());
        assertEquals(2, source.revision());
    }

    @Test
    public void deletedProjectComesBackAndOthersStay() throws Exception {
        backUp(old);
        old.registry.unpublish(notes.id());
        old.discard(notes.id());

        BackupRestore.Result result = restore(old);

        assertEquals(List.of("Notes"), result.restored());
        assertEquals("Notes", old.registry.get(notes.id()).title());
    }

    @Test
    public void originalProjectIsReplacedOnlyWhileItNeverSignedAnApp() throws Exception {
        ProjectIdentity original = old.registry.get(ORIGINAL);
        ProjectSourceStore source = new ProjectSourceStore(original);
        source.initialize();
        source.commit(0, Map.of(source.mainPath(), bytes("my counter")), Set.of());
        backUp(old);

        FakePhone untouched = new FakePhone(temp.newFolder("untouched"));
        assertEquals(List.of(), replaced(untouched));
        restore(untouched);
        ProjectSourceStore filled = new ProjectSourceStore(untouched.registry.get(ORIGINAL));
        assertEquals("my counter", filled.readSource());
        assertArrayEquals(old.certificate(ORIGINAL), untouched.certificate(ORIGINAL));

        FakePhone edited = new FakePhone(temp.newFolder("edited"));
        ProjectSourceStore mine = new ProjectSourceStore(edited.registry.ensureLegacyProject());
        mine.initialize();
        mine.commit(0, Map.of(mine.mainPath(), bytes("other work")), Set.of());
        mine.brief().write("Other plan");
        edited.runs.add(ORIGINAL);
        assertEquals(List.of(ORIGINAL), replaced(edited));
        assertEquals(3, restore(edited).restored().size());
        assertEquals("my counter", mine.readSource());
        assertEquals("", mine.brief().read());
        assertArrayEquals(old.certificate(ORIGINAL), edited.certificate(ORIGINAL));
        assertEquals(3, restore(edited).kept().size());

        FakePhone built = new FakePhone(temp.newFolder("built"));
        built.signers.put(
                ORIGINAL, new BackupExport.Signer(PortableSigningIdentity.create(), new byte[0]));
        ProjectSourceStore signed = new ProjectSourceStore(built.registry.ensureLegacyProject());
        signed.initialize();
        signed.commit(0, Map.of(signed.mainPath(), bytes("built work")), Set.of());
        byte[] before = built.certificate(ORIGINAL);
        assertEquals(List.of(), replaced(built));
        assertEquals(1, restore(built).kept().size());
        assertArrayEquals(before, built.certificate(ORIGINAL));
        assertEquals("built work", signed.readSource());
    }

    @Test
    public void interruptedRestoreShowsNothingHalfDoneAndCanBeRepeated() throws Exception {
        ProjectIdentity original = old.registry.get(ORIGINAL);
        old.versions.put(ORIGINAL, 4);
        backUp(old);
        for (String step : List.of("saveSigner", "raiseNextVersion")) {
            FakePhone fresh = new FakePhone(temp.newFolder("cut-" + step));
            ProjectSourceStore started =
                    new ProjectSourceStore(fresh.registry.ensureLegacyProject());
            started.initialize();
            started.commit(0, Map.of(started.mainPath(), bytes("started")), Set.of());
            fresh.failing = step;
            BackupRestore.Result first = restore(fresh);
            assertEquals(3, first.failed().size());
            assertEquals(1, fresh.registry.list().size());
            assertTrue(fresh.registry.unpublished().isEmpty());

            fresh.failing = null;
            BackupRestore.Result second = restore(fresh);
            assertEquals(3, second.restored().size());
            assertArrayEquals(old.certificate(ORIGINAL), fresh.certificate(ORIGINAL));
            assertEquals(4, fresh.savedNextVersion(original));
        }
    }

    @Test
    public void processDeathBeforePublishingLeavesAnUnlistedProjectThatRestoreReplaces()
            throws Exception {
        backUp(old);
        FakePhone fresh = new FakePhone(temp.newFolder("killed"));
        ProjectIdentity partial = fresh.registry.reserve(notes.id(), "Notes");
        new ProjectSourceStore(partial).initialize();
        fresh.signers.put(
                notes.id(), new BackupExport.Signer(PortableSigningIdentity.create(), new byte[0]));
        assertEquals(List.of(notes.id()), fresh.registry.unpublished());

        assertTrue(restore(fresh).restored().contains("Notes"));
        assertArrayEquals(old.certificate(notes.id()), fresh.certificate(notes.id()));
    }

    @Test
    public void appInstalledWithAnotherKeyFailsAloneAndKeepsTheRest() throws Exception {
        backUp(old);
        FakePhone fresh = new FakePhone(temp.newFolder("other-key"));
        fresh.refused.add(notes.id());

        BackupRestore.Result result = restore(fresh);

        assertEquals(List.of("Notes"), result.failed());
        assertEquals(2, result.restored().size());
        assertThrows(IllegalArgumentException.class, () -> fresh.registry.get(notes.id()));
    }

    @Test
    public void oneUnreadableProjectDoesNotStopTheBackup() throws Exception {
        old.refused.add(water.id());

        BackupExport.Result saved = backUp(old);

        assertEquals(List.of(water), saved.failed());
        assertEquals(2, saved.saved().size());
        assertEquals(2, restore(new FakePhone(temp.newFolder("two"))).restored().size());
    }

    @Test
    public void nothingIsLeftBehindWhenNoProjectCanBeBackedUp() throws Exception {
        for (ProjectIdentity project : old.registry.list()) old.refused.add(project.id());
        assertThrows(IOException.class, () -> backUp(old));
        assertFalse(file.exists());
    }

    @Test
    public void lastBackupNamesProjectsItDoesNotHold() throws Exception {
        List<ProjectIdentity> projects = List.of(notes, water);
        assertTrue(BackupSettings.lastBackup(null, Set.of(), projects).startsWith("No backup"));
        assertEquals(
                "Last backup: 24 Dec 2026.",
                BackupSettings.lastBackup("24 Dec 2026", Set.of(notes.id(), water.id()), projects));
        assertEquals(
                "Last backup: 24 Dec 2026. Not in it: Water tracker.",
                BackupSettings.lastBackup("24 Dec 2026", Set.of(notes.id()), projects));
    }

    private BackupExport.Result backUp(FakePhone phone) throws Exception {
        List<Integer> progress = new ArrayList<>();
        BackupExport.Result result =
                BackupExport.write(
                        phone.registry.list(),
                        phone,
                        file,
                        PHRASE,
                        (number, total) -> progress.add(number));
        assertEquals(List.of(1, 2, 3), progress);
        return result;
    }

    private BackupRestore.Result restore(FakePhone phone) throws Exception {
        return new BackupRestore(phone.registry, phone).restore(file, key());
    }

    /** The projects whose restore would overwrite work. */
    private List<String> replaced(FakePhone phone) throws Exception {
        return new BackupRestore(phone.registry, phone)
                .inspect(file, key()).stream()
                        .filter(BackupRestore.Found::replaces)
                        .map(BackupRestore.Found::projectId)
                        .toList();
    }

    private BackupArchive.Key key() throws Exception {
        try (InputStream input = new FileInputStream(file)) {
            return BackupArchive.unlock(input, PHRASE);
        }
    }

    private static void assertSameFiles(Map<String, byte[]> expected, Map<String, byte[]> actual) {
        assertEquals(expected.keySet(), actual.keySet());
        for (String path : expected.keySet())
            assertTrue(path, Arrays.equals(expected.get(path), actual.get(path)));
    }

    private static byte[] bytes(String text) {
        return text.getBytes(StandardCharsets.UTF_8);
    }

    private static final class FakePhone implements BackupExport.Phone, BackupRestore.Phone {
        final ProjectRegistry registry;
        final Map<String, BackupExport.Signer> signers = new HashMap<>();
        final Map<String, Integer> versions = new HashMap<>();
        final Set<String> refused = new HashSet<>();
        final Set<String> runs = new HashSet<>();
        String failing;

        FakePhone(File files) {
            registry = new ProjectRegistry(new File(files, "projects"));
        }

        @Override
        public BackupExport.Signer signer(ProjectIdentity project) throws Exception {
            if (refused.contains(project.id())) throw new SecurityException("Another key");
            BackupExport.Signer signer = signers.get(project.id());
            if (signer == null) {
                signer = new BackupExport.Signer(PortableSigningIdentity.create(), new byte[0]);
                signers.put(project.id(), signer);
            }
            return signer;
        }

        @Override
        public int lastVersion(ProjectIdentity project) {
            return Math.max(1, savedNextVersion(project) - 1);
        }

        @Override
        public byte[] certificate(String projectId) throws Exception {
            BackupExport.Signer signer = signers.get(projectId);
            return signer == null ? null : signer.identity().certificate().getEncoded();
        }

        @Override
        public void saveSigner(String projectId, PortableSigningIdentity signer, byte[] lineage)
                throws Exception {
            step("saveSigner");
            if (signers.containsKey(projectId)) throw new IllegalStateException("Has a key");
            signers.put(projectId, new BackupExport.Signer(signer, lineage));
        }

        @Override
        public int nextVersion(ProjectBackup backup) {
            if (refused.contains(backup.projectId)) throw new SecurityException("Another key");
            return backup.versionCode + 1;
        }

        @Override
        public int savedNextVersion(ProjectIdentity project) {
            return versions.getOrDefault(project.id(), 1);
        }

        @Override
        public void raiseNextVersion(ProjectIdentity project, int next) throws Exception {
            step("raiseNextVersion");
            versions.merge(project.id(), next, Math::max);
        }

        @Override
        public boolean hasRuns(String projectId) {
            return runs.contains(projectId);
        }

        @Override
        public void discard(String projectId) throws Exception {
            signers.remove(projectId);
            registry.purge(projectId);
        }

        private void step(String name) throws IOException {
            if (name.equals(failing)) throw new IOException("Interrupted at " + name);
        }
    }
}
