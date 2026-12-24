package dev.smallwright.controller;

import dev.smallwright.project.ChatStore;
import dev.smallwright.project.ProjectIdentity;
import dev.smallwright.project.ProjectRegistry;
import java.io.IOException;

final class NewApp {
    private NewApp() {}

    static ProjectIdentity open(ProjectRegistry projects, ChatStore chats) throws IOException {
        for (ProjectIdentity project : projects.list())
            if (isUntouched(project, chats)) return project;
        return projects.createUnnamed();
    }

    private static boolean isUntouched(ProjectIdentity project, ChatStore chats) {
        if (project.isNamed() || ProjectRegistry.isOriginal(project.id())) return false;
        try {
            for (ChatStore.Chat chat : chats.listChats(project.id()))
                if (!chats.listMessages(project.id(), chat.id).isEmpty()) return false;
            ProjectSourceStore source = new ProjectSourceStore(project);
            source.initialize();
            return source.isPristineDefaultSnapshot();
        } catch (IOException | RuntimeException unreadable) {
            return false;
        }
    }
}
