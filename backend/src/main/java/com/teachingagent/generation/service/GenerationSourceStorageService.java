package com.teachingagent.generation.service;

import com.teachingagent.infra.adapter.ObjectStorageAdapter;
import org.springframework.stereotype.Service;

@Service
public class GenerationSourceStorageService {

    private final ObjectStorageAdapter objectStorageAdapter;

    public GenerationSourceStorageService(ObjectStorageAdapter objectStorageAdapter) {
        this.objectStorageAdapter = objectStorageAdapter;
    }

    public StoredFile store(String projectId,
                            String generationJobId,
                            String generationSourceId,
                            int versionNo,
                            String fileName,
                            byte[] content,
                            String mimeType) {
        String safeFileName = sanitizeFileName(fileName, "source.bin");
        String storageKey = "projects/" + projectId
                + "/generation-jobs/" + generationJobId
                + "/sources/" + generationSourceId
                + "/v" + versionNo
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
