package com.teachingagent.generation.service;

public record StoredFile(
        String storageProvider,
        String storageKey,
        String storagePath,
        String checksum
) {
}
