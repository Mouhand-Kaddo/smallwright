package dev.smallwright.controller;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public final class BackupArchiveTest {
    private static final char[] PHRASE = "disposable backup phrase 42".toCharArray();
    private static final int HEADER = 21;

    @Test
    public void recordsComeBackInOrderAndAreNotReadable() throws Exception {
        byte[] sealed = seal("first project", "second project");

        List<byte[]> records = open(sealed, PHRASE);

        assertEquals(2, records.size());
        assertArrayEquals(bytes("first project"), records.get(0));
        assertArrayEquals(bytes("second project"), records.get(1));
        assertFalse(new String(sealed, StandardCharsets.ISO_8859_1).contains("project"));
        assertFalse(Arrays.equals(sealed, seal("first project", "second project")));
    }

    @Test
    public void wrongPhraseIsRefused() throws Exception {
        byte[] sealed = seal("project");
        assertThrows(
                GeneralSecurityException.class,
                () -> open(sealed, "a different backup phrase".toCharArray()));
    }

    @Test
    public void everyChangedByteIsRefused() throws Exception {
        byte[] sealed = seal("a", "b");
        BackupArchive.Key key = BackupArchive.unlock(new ByteArrayInputStream(sealed), PHRASE);
        for (int offset = 0; offset < sealed.length; offset++) {
            byte[] changed = sealed.clone();
            changed[offset] ^= 1;
            assertThrows(
                    "offset " + offset,
                    GeneralSecurityException.class,
                    () -> readAll(changed, key));
        }
    }

    @Test
    public void cutReorderedAndExtendedFilesAreRefused() throws Exception {
        byte[] sealed = seal("aaaa", "bbbb");
        BackupArchive.Key key = BackupArchive.unlock(new ByteArrayInputStream(sealed), PHRASE);
        for (int length = HEADER; length < sealed.length; length++) {
            byte[] cut = Arrays.copyOf(sealed, length);
            assertThrows(
                    "length " + length, GeneralSecurityException.class, () -> readAll(cut, key));
        }
        int record = 4 + 4 + 16;
        ByteBuffer swapped = ByteBuffer.wrap(sealed.clone());
        swapped.position(HEADER);
        swapped.put(sealed, HEADER + record, record).put(sealed, HEADER, record);
        assertThrows(GeneralSecurityException.class, () -> readAll(swapped.array(), key));
        // Dropping the last project must not look like a complete backup.
        ByteBuffer dropped = ByteBuffer.allocate(sealed.length - record);
        dropped.put(sealed, 0, HEADER + record);
        dropped.put(sealed, HEADER + 2 * record, sealed.length - HEADER - 2 * record);
        assertThrows(GeneralSecurityException.class, () -> readAll(dropped.array(), key));
        assertThrows(
                GeneralSecurityException.class,
                () -> readAll(Arrays.copyOf(sealed, sealed.length + 1), key));
    }

    @Test
    public void otherFilesAndUnusableInputsAreRefused() throws Exception {
        assertThrows(GeneralSecurityException.class, () -> open(new byte[0], PHRASE));
        assertThrows(GeneralSecurityException.class, () -> open(new byte[100], PHRASE));
        assertThrows(
                IllegalArgumentException.class,
                () -> BackupArchive.newKey("eleven char".toCharArray()));
        BackupArchive.Writer writer =
                new BackupArchive.Writer(new ByteArrayOutputStream(), BackupArchive.newKey(PHRASE));
        assertThrows(IOException.class, () -> writer.add(new byte[0]));
        assertThrows(
                IOException.class, () -> writer.add(new byte[BackupArchive.MAX_RECORD_BYTES + 1]));
        writer.finish();
        assertThrows(IllegalStateException.class, () -> writer.add(new byte[1]));
    }

    private static byte[] seal(String... records) throws Exception {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        BackupArchive.Writer writer = new BackupArchive.Writer(bytes, BackupArchive.newKey(PHRASE));
        for (String record : records) writer.add(bytes(record));
        writer.finish();
        return bytes.toByteArray();
    }

    private static List<byte[]> open(byte[] sealed, char[] phrase) throws Exception {
        return readAll(sealed, BackupArchive.unlock(new ByteArrayInputStream(sealed), phrase));
    }

    private static List<byte[]> readAll(byte[] sealed, BackupArchive.Key key) throws Exception {
        List<byte[]> records = new ArrayList<>();
        try (BackupArchive.Reader reader =
                new BackupArchive.Reader(new ByteArrayInputStream(sealed), key)) {
            byte[] record;
            while ((record = reader.next()) != null) records.add(record);
            assertNull(reader.next());
        }
        return records;
    }

    private static byte[] bytes(String text) {
        return text.getBytes(StandardCharsets.UTF_8);
    }
}
