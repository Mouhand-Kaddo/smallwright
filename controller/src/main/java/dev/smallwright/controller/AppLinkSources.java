package dev.smallwright.controller;

import dev.smallwright.project.ProjectStore;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.w3c.dom.Document;
import org.w3c.dom.Element;

final class AppLinkSources {
    static final String CONTROLLER_PACKAGE = "dev.smallwright.controller";
    static final String EXTRA_REPORT = "dev.smallwright.controller.extra.CRASH_REPORT";
    static final String EXTRA_ACTIVITY = "dev.smallwright.controller.extra.ACTIVITY";
    static final String EXTRA_STEPS = "dev.smallwright.controller.extra.STEPS";
    static final String EXTRA_THEME = "dev.smallwright.controller.extra.THEME";
    static final String EXTRA_DONE = "dev.smallwright.controller.extra.STEPS_DONE";
    static final String EXTRA_PROBLEM = "dev.smallwright.controller.extra.PROBLEM";
    static final String LOOK = "Look";
    static final String CRASH = "Crash";
    static final String STARTER = "Starter";
    private static final String ANDROID = "http://schemas.android.com/apk/res/android";
    private static final List<String> TEMPLATES =
            List.of("BuilderLink.java", "Hands.java", "SavedData.java");
    private static final String CONFIG_CHANGES =
            "orientation|screenSize|screenLayout|smallestScreenSize|keyboardHidden|uiMode|density"
                    + "|fontScale|locale|layoutDirection";
    private static final List<String> COMPONENTS =
            List.of("activity", "activity-alias", "service", "receiver", "provider");

    private AppLinkSources() {}

    static boolean applies(String packageName) {
        return !ProjectSourceStore.PACKAGE_NAME.equals(packageName);
    }

    static String component(String packageName, String nested) {
        return packageName + "." + ProjectStore.BUILDER_SUBPACKAGE + ".BuilderLink$" + nested;
    }

    static boolean allowsTaskAffinity(String packageName, String activity, String affinity) {
        return packageName.equals(affinity)
                || applies(packageName)
                        && component(packageName, CRASH).equals(activity)
                        && reserved(packageName).equals(affinity);
    }

    static boolean allowsLinkComponent(
            String packageName, String component, boolean exported, String process) {
        boolean ours = applies(packageName);
        if (component(packageName, LOOK).equals(component))
            return ours
                    && exported
                    && (linkProcess(packageName).equals(process) || packageName.equals(process));
        if (component(packageName, CRASH).equals(component))
            return ours && !exported && linkProcess(packageName).equals(process);
        if (component(packageName, STARTER).equals(component))
            return ours && !exported && packageName.equals(process);
        return true;
    }

    static Map<String, byte[]> files(String packageName, byte[] controllerCertificateSha256)
            throws IOException {
        if (!applies(packageName)) return Map.of();
        if (controllerCertificateSha256 == null || controllerCertificateSha256.length != 32)
            throw new IOException("The builder's signing certificate is unknown");
        Map<String, byte[]> files = new TreeMap<>();
        for (String template : TEMPLATES)
            files.put(
                    "java/"
                            + packageName.replace('.', '/')
                            + "/"
                            + ProjectStore.BUILDER_SUBPACKAGE
                            + "/"
                            + template,
                    filled(template, packageName, controllerCertificateSha256)
                            .getBytes(StandardCharsets.UTF_8));
        return files;
    }

    private static String linkProcess(String packageName) {
        return packageName + ":" + ProjectStore.BUILDER_SUBPACKAGE;
    }

    private static String filled(
            String name, String packageName, byte[] controllerCertificateSha256)
            throws IOException {
        String source;
        try (InputStream template = AppLinkSources.class.getResourceAsStream(name + ".txt")) {
            if (template == null) throw new IOException("The builder's app code is missing");
            java.io.ByteArrayOutputStream bytes = new java.io.ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            int read;
            while ((read = template.read(buffer)) != -1) bytes.write(buffer, 0, read);
            source = bytes.toString(StandardCharsets.UTF_8.name());
        }
        source =
                source.replace("@PACKAGE@", packageName)
                        .replace("@CONTROLLER@", CONTROLLER_PACKAGE)
                        .replace("@CONTROLLER_CERT_SHA256@", hex(controllerCertificateSha256))
                        .replace("@REPORT_ACTIVITY@", AppReportActivity.class.getName())
                        .replace("@EXTRA_REPORT@", EXTRA_REPORT)
                        .replace("@EXTRA_ACTIVITY@", EXTRA_ACTIVITY)
                        .replace("@EXTRA_STEPS@", EXTRA_STEPS)
                        .replace("@EXTRA_THEME@", EXTRA_THEME)
                        .replace("@EXTRA_DONE@", EXTRA_DONE)
                        .replace("@EXTRA_PROBLEM@", EXTRA_PROBLEM)
                        .replace(
                                "@MAX_REPORT_BYTES@",
                                Integer.toString(CrashReportImport.MAX_BYTES));
        if (source.matches("(?s).*@[A-Z_0-9]+@.*"))
            throw new IOException("The builder's app code is incomplete");
        return source;
    }

    static void refuseReserved(Element application, String packageName)
            throws AppManifestPolicy.Refused {
        if (!applies(packageName)) return;
        String reserved = reserved(packageName);
        for (String kind : COMPONENTS)
            for (Element component : AppManifestPolicy.children(application, kind))
                for (String attribute : List.of("name", "targetActivity", "authorities"))
                    for (String value : component.getAttributeNS(ANDROID, attribute).split(";")) {
                        String named =
                                attribute.equals("authorities")
                                        ? value.trim()
                                        : AppManifestPolicy.className(value.trim(), packageName);
                        if (!value.isBlank()
                                && (named.equals(reserved) || named.startsWith(reserved + ".")))
                            throw new AppManifestPolicy.Refused(
                                    "AndroidManifest.xml: "
                                            + reserved
                                            + " belongs to the builder, which adds it to every"
                                            + " app by itself; remove the <"
                                            + kind
                                            + "> that names it.");
                    }
    }

    static String withEntries(String manifest, String packageName)
            throws AppManifestPolicy.Refused {
        if (!applies(packageName)) return manifest;
        Document document = AppManifestPolicy.parse(manifest);
        Element root = document.getDocumentElement();
        String prefix = AppManifestPolicy.androidPrefix(root);
        List<Element> applications = AppManifestPolicy.children(root, "application");
        if (applications.size() != 1)
            throw new AppManifestPolicy.Refused(
                    "AndroidManifest.xml needs exactly one <application> element.");
        Element application = applications.get(0);
        refuseReserved(application, packageName);
        String reserved = reserved(packageName);
        Element queries = first(root, "queries");
        if (queries == null) {
            queries = document.createElement("queries");
            root.insertBefore(queries, application);
        }
        Element controller = document.createElement("package");
        set(controller, prefix, "name", CONTROLLER_PACKAGE);
        queries.appendChild(controller);
        Element starter = document.createElement("provider");
        set(starter, prefix, "name", component(packageName, STARTER));
        set(starter, prefix, "authorities", reserved);
        set(starter, prefix, "exported", "false");
        set(starter, prefix, "grantUriPermissions", "true");
        set(starter, prefix, "initOrder", "1000");
        application.appendChild(starter);
        Element look = document.createElement("activity");
        set(look, prefix, "name", component(packageName, LOOK));
        set(look, prefix, "exported", "true");
        set(look, prefix, "process", ":" + ProjectStore.BUILDER_SUBPACKAGE);
        set(look, prefix, "excludeFromRecents", "true");
        set(look, prefix, "configChanges", CONFIG_CHANGES);
        set(look, prefix, "theme", "@android:style/Theme.Translucent.NoTitleBar");
        application.appendChild(look);
        Element crash = document.createElement("activity");
        set(crash, prefix, "name", component(packageName, CRASH));
        set(crash, prefix, "exported", "false");
        set(crash, prefix, "process", ":" + ProjectStore.BUILDER_SUBPACKAGE);
        set(crash, prefix, "taskAffinity", reserved);
        set(crash, prefix, "excludeFromRecents", "true");
        set(crash, prefix, "theme", "@android:style/Theme.Translucent.NoTitleBar");
        application.appendChild(crash);
        return AppManifestPolicy.write(root);
    }

    private static String reserved(String packageName) {
        return packageName + "." + ProjectStore.BUILDER_SUBPACKAGE;
    }

    private static Element first(Element parent, String tag) {
        List<Element> found = AppManifestPolicy.children(parent, tag);
        return found.isEmpty() ? null : found.get(0);
    }

    private static void set(Element element, String prefix, String name, String value) {
        element.setAttributeNS(ANDROID, prefix + ":" + name, value);
    }

    static String hex(byte[] bytes) {
        StringBuilder hex = new StringBuilder(bytes.length * 2);
        for (byte value : bytes)
            hex.append(Character.forDigit((value >> 4) & 15, 16))
                    .append(Character.forDigit(value & 15, 16));
        return hex.toString();
    }
}
