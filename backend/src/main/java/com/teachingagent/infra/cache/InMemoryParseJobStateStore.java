package com.teachingagent.infra.cache;

import org.springframework.context.annotation.Primary;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

@Component
@Primary
@ConditionalOnProperty(name = "app.session.store", havingValue = "memory", matchIfMissing = true)
public class InMemoryParseJobStateStore implements ParseJobStateStore {
    private static final int MAX_ENTRIES = 5000;

    private final Map<String, String> states = Collections.synchronizedMap(new LinkedHashMap<>(16, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, String> eldest) {
            return size() > MAX_ENTRIES;
        }
    });

    @Override
    public void saveStage(String parseJobId, String stage) {
        states.put(parseJobId, stage);
    }

    @Override
    public Optional<String> getStage(String parseJobId) {
        return Optional.ofNullable(states.get(parseJobId));
    }
}
