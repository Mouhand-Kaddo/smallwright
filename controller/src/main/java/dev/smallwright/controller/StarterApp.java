package dev.smallwright.controller;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

final class StarterApp {
    private static final String DIRECTORY = "starter/";
    private static final String MAIN = "MainActivity.java.txt";
    private static final String PLATFORM_THEME = "@android:style/Theme.Material.Light.NoActionBar";
    private static final List<String> RESOURCES =
            List.of(
                    "res/color/button_text.xml",
                    "res/drawable/button.xml",
                    "res/drawable/button_soft.xml",
                    "res/drawable/button_text.xml",
                    "res/drawable/card.xml",
                    "res/drawable/field.xml",
                    "res/layout/main.xml",
                    "res/values-night/colors.xml",
                    "res/values-night/theme.xml",
                    "res/values/colors.xml",
                    "res/values/styles.xml",
                    "res/values/theme.xml");

    private StarterApp() {}

    static Map<String, byte[]> files(String packageName, String mainPath) throws IOException {
        Map<String, byte[]> files = new TreeMap<>();
        for (String resource : RESOURCES) files.put(resource, read(resource));
        String main = new String(read(MAIN), StandardCharsets.UTF_8);
        files.put(
                mainPath, main.replace("@PACKAGE@", packageName).getBytes(StandardCharsets.UTF_8));
        files.put(
                AppManifestPolicy.PATH,
                ProjectSourceStore.exportManifest(packageName)
                        .replace(PLATFORM_THEME, "@style/AppTheme")
                        .getBytes(StandardCharsets.UTF_8));
        return files;
    }

    private static byte[] read(String name) throws IOException {
        try (InputStream file = StarterApp.class.getResourceAsStream(DIRECTORY + name)) {
            if (file == null) throw new IOException("The starter app is missing " + name);
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            int read;
            while ((read = file.read(buffer)) != -1) bytes.write(buffer, 0, read);
            return bytes.toByteArray();
        }
    }
}
