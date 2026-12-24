package dev.smallwright.controller;

import java.io.IOException;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Set;
import javax.xml.parsers.DocumentBuilderFactory;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;
import org.xml.sax.InputSource;

final class AppName {
    private static final String STRING = "@string/";
    private static final Set<String> STARTER_NAMES =
            Set.of("Smallwright App", "Smallwright Counter");
    private static final int MAX_LENGTH = 60;

    private AppName() {}

    static String in(ProjectSourceStore source) {
        try {
            return in(source.readRevision(source.revision()));
        } catch (IOException | RuntimeException unreadable) {
            return null;
        }
    }

    static String in(Map<String, byte[]> files) {
        byte[] manifest = files.get(AppManifestPolicy.PATH);
        if (manifest == null) return null;
        try {
            String label =
                    AppManifestPolicy.launcherLabel(new String(manifest, StandardCharsets.UTF_8));
            if (label.startsWith(STRING))
                label = stringResource(files, label.substring(STRING.length()));
            return label == null ? null : usable(label);
        } catch (IOException unusable) {
            return null;
        }
    }

    private static String usable(String label) {
        String name =
                label.replaceAll("\\\\n", " ")
                        .replaceAll("\\\\(.)", "$1")
                        .replaceAll("[\\s\\p{Cntrl}]+", " ")
                        .strip();
        boolean readable =
                !name.isEmpty()
                        && !name.startsWith("@")
                        && name.length() <= MAX_LENGTH
                        && !STARTER_NAMES.contains(name);
        return readable ? name : null;
    }

    private static String stringResource(Map<String, byte[]> files, String name) {
        for (Map.Entry<String, byte[]> file : files.entrySet()) {
            if (!file.getKey().matches("res/values/[^/]+\\.xml")) continue;
            String found =
                    stringResource(new String(file.getValue(), StandardCharsets.UTF_8), name);
            if (found != null) return found;
        }
        return null;
    }

    private static String stringResource(String xml, String name) {
        if (xml.contains("<!DOCTYPE") || xml.contains("<!ENTITY")) return null;
        try {
            NodeList strings =
                    DocumentBuilderFactory.newInstance()
                            .newDocumentBuilder()
                            .parse(new InputSource(new StringReader(xml)))
                            .getElementsByTagName("string");
            for (int index = 0; index < strings.getLength(); index++) {
                Element string = (Element) strings.item(index);
                if (name.equals(string.getAttribute("name"))) return string.getTextContent();
            }
            return null;
        } catch (Exception malformed) {
            return null;
        }
    }
}
