package dev.smallwright.controller;

import android.content.Context;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.drawable.Drawable;
import android.util.Log;
import dev.smallwright.controller.ui.AppRow;
import dev.smallwright.controller.ui.AppRowState;
import dev.smallwright.project.ChatStore;
import dev.smallwright.project.ProjectIdentity;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * What the list of apps says about each project. It only describes: it trusts the receipt and the
 * installed version number, and nothing is installed or accepted on its word.
 */
final class AppsList {
    private static final int ICON_DP = 36;

    private AppsList() {}

    /** One row per project, in the same order; reads files, so not on the main thread. */
    static List<AppRow> read(
            Context context, List<ProjectIdentity> projects, ChatStore chats, String runningId) {
        List<AppRow> rows = new ArrayList<>();
        for (ProjectIdentity project : projects) {
            String chat = "";
            long changed = project.directory().lastModified();
            try {
                chat = openChat(context, project, chats);
                changed = Math.max(changed, chats.changedAt(project.id()));
            } catch (IOException | RuntimeException unreadable) {
                Log.w("SmallwrightApps", "Could not read a project's chats", unreadable);
            }
            PackageInfo installed = installed(context, project);
            rows.add(
                    new AppRow(
                            project.id(),
                            project.title(),
                            chat,
                            project.id().equals(runningId)
                                    ? AppRowState.WORKING
                                    : state(project, installed),
                            changed,
                            icon(context, installed)));
        }
        return rows;
    }

    /** The title of the chat the project opens on: the one last picked, else the newest. */
    private static String openChat(Context context, ProjectIdentity project, ChatStore store)
            throws IOException {
        List<ChatStore.Chat> chats = store.listChats(project.id());
        if (chats.isEmpty()) return "";
        String picked =
                context.getSharedPreferences(MainActivity.CHAT_SELECTION, Context.MODE_PRIVATE)
                        .getString(project.id(), null);
        for (ChatStore.Chat chat : chats) if (chat.id.equals(picked)) return chat.title;
        return chats.get(0).title;
    }

    private static AppRowState state(ProjectIdentity project, PackageInfo installed) {
        try {
            SignedArtifactReceipt.Claim built = SignedArtifactReceipt.claim(project);
            return state(
                    new ProjectSourceStore(project).revision(),
                    built,
                    installed == null ? null : installed.getLongVersionCode());
        } catch (IOException | RuntimeException neverBuilt) {
            return AppRowState.IDLE;
        }
    }

    /** Where a project at {@code revision} stands, given its last build and installed version. */
    static AppRowState state(int revision, SignedArtifactReceipt.Claim built, Long installed) {
        if (built.revision() != revision) return AppRowState.IDLE;
        return installed != null && installed == built.versionCode()
                ? AppRowState.INSTALLED
                : AppRowState.INSTALL;
    }

    private static PackageInfo installed(Context context, ProjectIdentity project) {
        try {
            return context.getPackageManager().getPackageInfo(project.packageName(), 0);
        } catch (PackageManager.NameNotFoundException absent) {
            return null;
        }
    }

    /** The app's own icon, or null when it has none and Android would show a stand-in. */
    private static Bitmap icon(Context context, PackageInfo installed) {
        if (installed == null
                || installed.applicationInfo == null
                || installed.applicationInfo.icon == 0) return null;
        try {
            Drawable icon = installed.applicationInfo.loadIcon(context.getPackageManager());
            int side = Math.round(ICON_DP * context.getResources().getDisplayMetrics().density);
            Bitmap drawn = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888);
            icon.setBounds(0, 0, side, side);
            icon.draw(new Canvas(drawn));
            return drawn;
        } catch (RuntimeException broken) {
            Log.w("SmallwrightApps", "Could not draw an app's icon", broken);
            return null;
        }
    }
}
