package com.teachingagent.artifact.service;

import com.teachingagent.generation.service.StoredFile;
import com.teachingagent.infra.adapter.ObjectStorageAdapter;
import org.springframework.stereotype.Service;

@Service
public class ArtifactStorageService {

    private final ObjectStorageAdapter objectStorageAdapter;

    public ArtifactStorageService(ObjectStorageAdapter objectStorageAdapter) {
        this.objectStorageAdapter = objectStorageAdapter;
    }

    public StoredFile store(String projectId,
                            String generationJobId,
                            String artifactId,
                            String fileName,
                            byte[] content,
                            String mimeType) {
        String safeFileName = sanitizeFileName(fileName, "artifact.bin");
        String storageKey = "projects/" + projectId
                + "/generation-jobs/" + generationJobId
                + "/artifacts/" + artifactId
                + "/" + safeFileName;
        ObjectStorageAdapter.StoredObject storedObject = objectStorageAdapter.upload(storageKey, content, mimeType);
        return new StoredFile(objectStorageAdapter.provider(), storageKey, storedObject.storagePath(), storedObject.checksum());
    }

    private String sanitizeFileName(String fileName, String fallback) {
        if (fileName == null || fileName.isBlank()) {
            return fallback;
        }
        return fileName.replaceAll("[^A-Za-z0-9._-]", "_");
    }
}
