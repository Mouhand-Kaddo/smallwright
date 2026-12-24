package dev.smallwright.controller;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import dev.smallwright.project.ProjectIdentity;
import dev.smallwright.project.ProjectRegistry;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.xml.parsers.DocumentBuilderFactory;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public final class StarterAppTest {
    @Rule public TemporaryFolder temporaryFolder = new TemporaryFolder();

    private ProjectIdentity project;
    private ProjectSourceStore source;

    @Before
    public void newProject() throws Exception {
        project =
                new ProjectRegistry(new File(temporaryFolder.newFolder("files"), "projects"))
                        .create("Water");
        source = new ProjectSourceStore(project);
    }

    @Test
    public void aNewProjectStartsWithTheThemedStarterInItsOwnPackage() throws Exception {
        source.initialize();
        Map<String, byte[]> files = source.readRecoverySources(0);
        assertTrue(source.isPristineDefaultSnapshot());
        assertTrue(source.readSource().startsWith("package " + project.packageName() + ";"));
        assertTrue(text(files, "AndroidManifest.xml").contains("@style/AppTheme"));
        assertTrue(source.buildManifest(0, 4, Map.of()).contains("@style/AppTheme"));
        for (String path : files.keySet())
            if (path.endsWith(".xml"))
                DocumentBuilderFactory.newInstance()
                        .newDocumentBuilder()
                        .parse(new ByteArrayInputStream(files.get(path)));
    }

    @Test
    public void everyColourHasALightAndADarkValue() throws Exception {
        source.initialize();
        Map<String, byte[]> files = source.readRecoverySources(0);
        Set<String> light = names(text(files, "res/values/colors.xml"));
        assertFalse(light.isEmpty());
        assertEquals(light, names(text(files, "res/values-night/colors.xml")));
    }

    @Test
    public void textIsReadableOnEveryColourItSitsOn() throws Exception {
        source.initialize();
        Map<String, byte[]> files = source.readRecoverySources(0);
        for (String theme : Set.of("res/values/colors.xml", "res/values-night/colors.xml")) {
            String colors = text(files, theme);
            for (String behind : Set.of("background", "surface", "field")) {
                assertReadable(colors, "text", behind);
                assertReadable(colors, "text_soft", behind);
            }
            assertReadable(colors, "accent", "background");
            assertReadable(colors, "accent", "surface");
            assertReadable(colors, "error", "background");
            assertReadable(colors, "on_accent", "accent");
            assertReadable(colors, "on_accent_soft", "accent_soft");
        }
    }

    @Test
    public void aProjectStillOnTheEarlierStarterKeepsItsOwnTheme() throws Exception {
        source.initialize(
                Map.of(
                        source.mainPath(),
                        "class MainActivity {}".getBytes(StandardCharsets.UTF_8)));
        assertFalse(source.buildManifest(0, 2, Map.of()).contains("@style/AppTheme"));
    }

    private static void assertReadable(String colors, String front, String behind) {
        double one = luminance(colors, front) + 0.05;
        double two = luminance(colors, behind) + 0.05;
        double contrast = Math.max(one, two) / Math.min(one, two);
        assertTrue(front + " on " + behind + " is " + contrast, contrast >= 4.5);
    }

    private static double luminance(String colors, String name) {
        Matcher value = Pattern.compile("\"" + name + "\">#(\\w{6})<").matcher(colors);
        assertTrue(name, value.find());
        int rgb = Integer.parseInt(value.group(1), 16);
        return 0.2126 * linear(rgb >> 16) + 0.7152 * linear(rgb >> 8) + 0.0722 * linear(rgb);
    }

    private static double linear(int channel) {
        double value = (channel & 0xff) / 255.0;
        return value <= 0.04045 ? value / 12.92 : Math.pow((value + 0.055) / 1.055, 2.4);
    }

    private static Set<String> names(String colors) {
        Set<String> names = new TreeSet<>();
        Matcher name = Pattern.compile("name=\"(\\w+)\"").matcher(colors);
        while (name.find()) names.add(name.group(1));
        return names;
    }

    private static String text(Map<String, byte[]> files, String path) {
        return new String(files.get(path), StandardCharsets.UTF_8);
    }
}
