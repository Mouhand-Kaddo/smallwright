package dev.smallwright.controller;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import dev.smallwright.project.ChatStore;
import dev.smallwright.project.ProjectIdentity;
import dev.smallwright.project.ProjectRegistry;
import java.io.File;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public final class NewAppTest {
    @Rule public TemporaryFolder temporaryFolder = new TemporaryFolder();
    private ProjectRegistry projects;
    private ChatStore chats;

    @Before
    public void setUp() throws Exception {
        File files = temporaryFolder.newFolder("files");
        projects = new ProjectRegistry(new File(files, "projects"));
        chats = new ChatStore(new File(files, "chats"));
        projects.ensureLegacyProject();
    }

    @Test
    public void anUntouchedNewAppIsOpenedAgain() throws Exception {
        ProjectIdentity first = NewApp.open(projects, chats);
        chats.createChat(first.id(), "App ideas");

        assertFalse(first.isNamed());
        assertFalse(ProjectRegistry.isOriginal(first.id()));
        assertEquals(first, NewApp.open(projects, chats));
        assertEquals(2, projects.list().size());
    }

    @Test
    public void aNewAppWithAMessageIsLeftAlone() throws Exception {
        ProjectIdentity first = NewApp.open(projects, chats);
        ChatStore.Chat chat = chats.createChat(first.id(), "App ideas");
        chats.appendMessage(first.id(), chat.id, "user", "A tea timer", 0);

        assertNotEquals(first, NewApp.open(projects, chats));
        assertFalse(NewApp.isUntouched(first, chats));
        assertEquals("A tea timer", AppsList.firstRequest(first, chats));
    }

    @Test
    public void aNewAppStaysUntouchedAfterItIsOpenedWithoutAMessage() throws Exception {
        ProjectIdentity first = NewApp.open(projects, chats);
        new ProjectSourceStore(first).initialize();
        chats.createChat(first.id(), "App ideas");

        assertTrue(NewApp.isUntouched(first, chats));
        assertEquals("", AppsList.firstRequest(first, chats));
        assertEquals(first, NewApp.open(projects, chats));
    }

    @Test
    public void aNewAppWithChangedSourceIsLeftAlone() throws Exception {
        ProjectIdentity first = NewApp.open(projects, chats);
        ProjectSourceStore source = new ProjectSourceStore(first);
        source.initialize();
        source.writeSource(0, source.readSource() + "\n");

        assertNotEquals(first, NewApp.open(projects, chats));
    }
}
