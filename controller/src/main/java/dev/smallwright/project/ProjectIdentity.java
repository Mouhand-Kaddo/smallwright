package dev.smallwright.project;

import java.io.File;
import java.util.Objects;

public final class ProjectIdentity {
    private final String id;
    private final String title;
    private final String packageName;
    private final File directory;

    static final String NEW_TITLE = "New app";
    static final String ORIGINAL_TITLE = "My first app";

    ProjectIdentity(String id, String title, File directory) {
        this.id = id;
        this.title = title;
        this.packageName = packageName(id);
        this.directory = directory;
    }

    public static String packageName(String id) {
        return "counter-alpha".equals(id)
                ? "dev.smallwright.generated.counter"
                : "dev.smallwright.generated." + id;
    }

    public String id() {
        return id;
    }

    public String title() {
        return title;
    }

    public boolean isNamed() {
        return !NEW_TITLE.equals(title) && !ORIGINAL_TITLE.equals(title);
    }

    public String packageName() {
        return packageName;
    }

    public File directory() {
        return directory;
    }

    @Override
    public boolean equals(Object other) {
        if (!(other instanceof ProjectIdentity identity)) return false;
        return id.equals(identity.id)
                && packageName.equals(identity.packageName)
                && directory.equals(identity.directory);
    }

    @Override
    public int hashCode() {
        return Objects.hash(id, packageName, directory);
    }
}
