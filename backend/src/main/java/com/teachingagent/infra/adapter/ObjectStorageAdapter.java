package com.teachingagent.infra.adapter;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.OffsetDateTime;

public interface ObjectStorageAdapter {
    StoredObject upload(String key, byte[] content, String contentType);

    byte[] readObject(String storagePath);

    default InputStream readObjectStream(String storagePath) {
        return new ByteArrayInputStream(readObject(storagePath));
    }

    default Path readObjectToTempFile(String storagePath) throws IOException {
        Path tempFile = Files.createTempFile("teaching-agent-storage-", ".tmp");
        try (InputStream in = readObjectStream(storagePath)) {
            Files.copy(in, tempFile, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException ex) {
            Files.deleteIfExists(tempFile);
            throw ex;
        }
        return tempFile;
    }

    /** Removes an object; a missing object is not an error. */
    void delete(String storagePath);

    SignedAccessLink signGetLink(String storagePath, int expireSeconds);

    default StoredObjectMetadata head(String storagePath) {
        return null;
    }

    default boolean exists(String storagePath) {
        return head(storagePath) != null;
    }

    default String provider() {
        return "stub";
    }

    default boolean isHealthy() {
        return true;
    }

    record StoredObject(String storagePath, String checksum) {
    }

    record SignedAccessLink(String url, String method, OffsetDateTime expiresAt) {
    }

    record StoredObjectMetadata(String storagePath, Long contentLength, String contentType, String checksum) {
    }
}
