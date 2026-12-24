package dev.smallwright.controller;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.TreeMap;
import org.junit.Test;

public final class AppNameTest {
    @Test
    public void readsTheNameShownUnderTheIcon() {
        assertEquals("Water tracker", named("Water tracker", ""));
        assertEquals("Drink up", named("Water tracker", "Drink up"));
        assertEquals("Mum's list", named("Mum\\'s  list ", ""));
    }

    @Test
    public void readsANameKeptInTheStringsFile() {
        Map<String, byte[]> files = files("@string/app_name", "");
        assertNull(AppName.in(files));
        files.put(
                "res/values/words.xml",
                bytes(
                        "<resources><string name=\"other\">Other</string>"
                                + "<string name=\"app_name\">Tea timer</string></resources>"));
        assertEquals("Tea timer", AppName.in(files));
    }

    @Test
    public void anAppWithoutItsOwnNameHasNone() {
        assertNull(named("Smallwright App", ""));
        assertNull(named("Smallwright Counter", ""));
        assertNull(named("", ""));
        assertNull(named("@android:string/ok", ""));
        assertNull(named("x".repeat(61), ""));
        assertNull(AppName.in(Map.of()));
        assertNull(AppName.in(Map.of(AppManifestPolicy.PATH, bytes("<manifest"))));
    }

    @Test
    public void aStringsFileWithEntitiesIsNotRead() {
        Map<String, byte[]> files = files("@string/app_name", "");
        files.put(
                "res/values/strings.xml",
                bytes(
                        "<!DOCTYPE r [<!ENTITY x SYSTEM \"file:///etc/hosts\">]><resources>"
                                + "<string name=\"app_name\">&x;</string></resources>"));
        assertNull(AppName.in(files));
    }

    private static String named(String application, String activity) {
        return AppName.in(files(application, activity));
    }

    private static Map<String, byte[]> files(String application, String activity) {
        String manifest =
                "<manifest xmlns:android=\"http://schemas.android.com/apk/res/android\">"
                        + "<application android:label=\""
                        + application
                        + "\"><activity android:name=\".MainActivity\""
                        + (activity.isEmpty() ? "" : " android:label=\"" + activity + "\"")
                        + "><intent-filter><action android:name=\"android.intent.action.MAIN\"/>"
                        + "<category android:name=\"android.intent.category.LAUNCHER\"/>"
                        + "</intent-filter></activity></application></manifest>";
        return new TreeMap<>(Map.of(AppManifestPolicy.PATH, bytes(manifest)));
    }

    private static byte[] bytes(String text) {
        return text.getBytes(StandardCharsets.UTF_8);
    }
}
