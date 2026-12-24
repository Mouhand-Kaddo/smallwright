package dev.smallwright.controller;

import java.io.Closeable;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Arrays;
import javax.crypto.Cipher;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.PBEKeySpec;
import javax.crypto.spec.SecretKeySpec;

final class BackupArchive {
    static final int MIN_PHRASE = 12;
    static final int MAX_PHRASE = 1024;

    static final int MAX_RECORD_BYTES = 18 * 1024 * 1024;

    static final int MAX_RECORDS = 64;

    private static final byte[] MAGIC = {'S', 'W', 'B', 'K'};
    private static final byte VERSION = 1;
    private static final int PBKDF2_ITERATIONS = 600_000;
    private static final int SALT_BYTES = 16;
    private static final int TAG_BYTES = 16;
    private static final int HEADER_BYTES = MAGIC.length + 1 + SALT_BYTES;

    private BackupArchive() {}

    static boolean usablePhrase(char[] phrase) {
        return phrase != null && phrase.length >= MIN_PHRASE && phrase.length <= MAX_PHRASE;
    }

    static final class Key {
        private final byte[] header;
        private final byte[] secret;

        private Key(byte[] header, char[] phrase) throws GeneralSecurityException {
            if (!usablePhrase(phrase))
                throw new IllegalArgumentException("The backup phrase must be 12-1024 characters");
            this.header = header;
            PBEKeySpec specification =
                    new PBEKeySpec(
                            phrase,
                            Arrays.copyOfRange(header, HEADER_BYTES - SALT_BYTES, HEADER_BYTES),
                            PBKDF2_ITERATIONS,
                            256);
            try {
                secret =
                        SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
                                .generateSecret(specification)
                                .getEncoded();
            } finally {
                specification.clearPassword();
            }
        }

        void erase() {
            Arrays.fill(secret, (byte) 0);
        }

        private Cipher cipher(int mode, int position, boolean last)
                throws GeneralSecurityException {
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(
                    mode,
                    new SecretKeySpec(secret, "AES"),
                    new GCMParameterSpec(
                            TAG_BYTES * 8, ByteBuffer.allocate(12).putInt(8, position).array()));
            cipher.updateAAD(header);
            cipher.updateAAD(
                    ByteBuffer.allocate(5).putInt(position).put((byte) (last ? 1 : 0)).array());
            return cipher;
        }
    }

    static Key newKey(char[] phrase) throws GeneralSecurityException {
        byte[] salt = new byte[SALT_BYTES];
        new SecureRandom().nextBytes(salt);
        return new Key(
                ByteBuffer.allocate(HEADER_BYTES).put(MAGIC).put(VERSION).put(salt).array(),
                phrase);
    }

    static Key unlock(InputStream input, char[] phrase)
            throws IOException, GeneralSecurityException {
        return new Key(readHeader(new DataInputStream(input)), phrase);
    }

    private static byte[] readHeader(DataInputStream input)
            throws IOException, GeneralSecurityException {
        byte[] header = new byte[HEADER_BYTES];
        try {
            input.readFully(header);
        } catch (EOFException tooShort) {
            throw new GeneralSecurityException("Not a Smallwright backup", tooShort);
        }
        if (!Arrays.equals(Arrays.copyOf(header, MAGIC.length), MAGIC))
            throw new GeneralSecurityException("Not a Smallwright backup");
        if (header[MAGIC.length] != VERSION)
            throw new GeneralSecurityException("Unsupported backup version");
        return header;
    }

    static final class Writer {
        private final DataOutputStream output;
        private final Key key;
        private int position;
        private boolean finished;

        Writer(OutputStream output, Key key) throws IOException {
            this.output = new DataOutputStream(output);
            this.key = key;
            this.output.write(key.header);
        }

        void add(byte[] record) throws IOException, GeneralSecurityException {
            if (record == null || record.length == 0 || record.length > MAX_RECORD_BYTES)
                throw new IOException("Backup record has an unusable size");
            if (position >= MAX_RECORDS) throw new IOException("Too many backup records");
            write(record, false);
        }

        void finish() throws IOException, GeneralSecurityException {
            write(new byte[0], true);
            finished = true;
            output.flush();
        }

        private void write(byte[] record, boolean last)
                throws IOException, GeneralSecurityException {
            if (finished) throw new IllegalStateException("Backup is already finished");
            byte[] sealed = key.cipher(Cipher.ENCRYPT_MODE, position, last).doFinal(record);
            position++;
            output.writeInt(sealed.length);
            output.write(sealed);
        }
    }

    static final class Reader implements Closeable {
        private final DataInputStream input;
        private final Key key;
        private int position;
        private boolean finished;

        Reader(InputStream input, Key key) throws IOException, GeneralSecurityException {
            this.input = new DataInputStream(input);
            this.key = key;
            if (!Arrays.equals(readHeader(this.input), key.header))
                throw new GeneralSecurityException("Backup changed after it was unlocked");
        }

        byte[] next() throws IOException, GeneralSecurityException {
            if (finished) return null;
            byte[] sealed;
            try {
                int length = input.readInt();
                if (length < TAG_BYTES || length > MAX_RECORD_BYTES + TAG_BYTES)
                    throw new GeneralSecurityException("Backup record has an unusable size");
                sealed = new byte[length];
                input.readFully(sealed);
            } catch (EOFException cut) {
                throw new GeneralSecurityException("Backup is incomplete", cut);
            }
            boolean last = sealed.length == TAG_BYTES;
            if (!last && position >= MAX_RECORDS)
                throw new GeneralSecurityException("Too many backup records");
            byte[] record = key.cipher(Cipher.DECRYPT_MODE, position, last).doFinal(sealed);
            position++;
            if (!last) return record;
            if (input.read() != -1)
                throw new GeneralSecurityException("Backup has extra data at its end");
            finished = true;
            return null;
        }

        @Override
        public void close() throws IOException {
            input.close();
        }
    }
}
