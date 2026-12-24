package dev.smallwright.controller;

import com.android.apksig.SigningCertificateLineage;
import dev.smallwright.project.ProjectStore;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.Arrays;
import java.util.Map;
import java.util.TreeMap;

/**
 * What a backup keeps of one project: its name, saved source, brief, last app version and the key
 * that signs its updates. The encoded form holds the private key, so it only ever goes into a
 * {@link BackupArchive}.
 */
final class ProjectBackup {
    private static final int FORMAT = 1;
    private static final int MAX_NAME_BYTES = 1024;
    private static final int MAX_BRIEF_BYTES = 256 * 1024;
    private static final int MAX_IDENTITY_BYTES = 16 * 1024;
    private static final int MAX_LINEAGE_BYTES = 64 * 1024;

    final String projectId;
    final String title;

    /** The highest version the project's app was built with, at least 1. */
    final int versionCode;

    final Map<String, byte[]> files;
    final String brief;
    final PortableSigningIdentity signer;
    final byte[] lineage;

    ProjectBackup(
            String projectId,
            String title,
            int versionCode,
            Map<String, byte[]> files,
            String brief,
            PortableSigningIdentity signer,
            byte[] lineage)
            throws GeneralSecurityException {
        if (projectId == null
                || !projectId.matches("counter-alpha|app[0-9a-f]{32}")
                || title == null
                || title.isBlank()
                || versionCode < 1
                || versionCode >= Integer.MAX_VALUE - 1
                || files == null
                || files.isEmpty()
                || files.size() > ProjectStore.MAX_PROJECT_FILES
                || brief == null
                || signer == null
                || lineage == null) throw new GeneralSecurityException("Invalid project backup");
        if (lineage.length > 0) {
            try {
                if (!SigningCertificateLineage.readFromBytes(lineage)
                        .isCertificateLatestInLineage(signer.certificate()))
                    throw new GeneralSecurityException("Signing history ends with another key");
            } catch (IOException | RuntimeException malformed) {
                throw new GeneralSecurityException("Invalid signing history", malformed);
            }
        }
        this.projectId = projectId;
        this.title = title;
        this.versionCode = versionCode;
        this.files = new TreeMap<>(files);
        this.brief = brief;
        this.signer = signer;
        this.lineage = lineage.clone();
    }

    /** Holds the private key: erase it after use. */
    byte[] encode() throws GeneralSecurityException {
        WipingOutput bytes = new WipingOutput();
        byte[] key = signer.exportPkcs8();
        try {
            DataOutputStream output = new DataOutputStream(bytes);
            output.writeInt(FORMAT);
            text(output, projectId);
            text(output, title);
            output.writeInt(versionCode);
            text(output, brief);
            field(output, key);
            field(output, signer.certificate().getEncoded());
            field(output, lineage);
            output.writeInt(files.size());
            for (Map.Entry<String, byte[]> file : files.entrySet()) {
                text(output, file.getKey());
                field(output, file.getValue());
            }
            return bytes.toByteArray();
        } catch (IOException impossible) {
            throw new GeneralSecurityException("Could not encode the project", impossible);
        } finally {
            Arrays.fill(key, (byte) 0);
            bytes.erase();
        }
    }

    static ProjectBackup decode(byte[] encoded) throws GeneralSecurityException {
        byte[] key = null;
        try {
            DataInputStream input = new DataInputStream(new ByteArrayInputStream(encoded));
            if (input.readInt() != FORMAT)
                throw new GeneralSecurityException("Unsupported project backup");
            String projectId = text(input, MAX_NAME_BYTES);
            String title = text(input, MAX_NAME_BYTES);
            int versionCode = input.readInt();
            String brief = text(input, MAX_BRIEF_BYTES);
            key = field(input, MAX_IDENTITY_BYTES);
            byte[] certificate = field(input, MAX_IDENTITY_BYTES);
            byte[] lineage = field(input, MAX_LINEAGE_BYTES);
            int count = input.readInt();
            if (count < 1 || count > ProjectStore.MAX_PROJECT_FILES)
                throw new GeneralSecurityException("Invalid project file count");
            Map<String, byte[]> files = new TreeMap<>();
            for (int index = 0; index < count; index++) {
                String path = text(input, MAX_NAME_BYTES);
                if (files.put(path, field(input, ProjectStore.MAX_FILE_BYTES)) != null)
                    throw new GeneralSecurityException("Project file is listed twice");
            }
            if (input.available() != 0)
                throw new GeneralSecurityException("Project backup has extra data");
            return new ProjectBackup(
                    projectId,
                    title,
                    versionCode,
                    files,
                    brief,
                    PortableSigningIdentity.restore(key, certificate),
                    lineage);
        } catch (IOException malformed) {
            throw new GeneralSecurityException("Invalid project backup", malformed);
        } finally {
            if (key != null) Arrays.fill(key, (byte) 0);
        }
    }

    private static void text(DataOutputStream output, String value) throws IOException {
        field(output, value.getBytes(StandardCharsets.UTF_8));
    }

    private static void field(DataOutputStream output, byte[] value) throws IOException {
        output.writeInt(value.length);
        output.write(value);
    }

    private static String text(DataInputStream input, int maximum)
            throws IOException, GeneralSecurityException {
        return new String(field(input, maximum), StandardCharsets.UTF_8);
    }

    private static byte[] field(DataInputStream input, int maximum)
            throws IOException, GeneralSecurityException {
        int length = input.readInt();
        if (length < 0 || length > maximum || length > input.available())
            throw new GeneralSecurityException("Invalid project backup field");
        byte[] value = new byte[length];
        input.readFully(value);
        return value;
    }

    private static final class WipingOutput extends ByteArrayOutputStream {
        void erase() {
            Arrays.fill(buf, (byte) 0);
        }
    }
}
