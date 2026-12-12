package com.teachingagent.infra.cache;

import java.util.Optional;

public interface ParseJobStateStore {
    void saveStage(String parseJobId, String stage);

    Optional<String> getStage(String parseJobId);
}
