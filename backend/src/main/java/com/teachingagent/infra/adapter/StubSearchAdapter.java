package com.teachingagent.infra.adapter;

import org.springframework.stereotype.Component;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Component
@ConditionalOnProperty(name = "app.providers.search", havingValue = "stub", matchIfMissing = true)
public class StubSearchAdapter implements SearchAdapter {
    private final Map<String, FragmentDocument> indexed = new ConcurrentHashMap<>();

    @Override
    public boolean isHealthy() {
        return true;
    }

    @Override
    public void indexFragment(FragmentDocument fragmentDocument) {
        indexed.put(fragmentDocument.id(), fragmentDocument);
    }

    @Override
    public List<FragmentDocument> searchFragments(String projectId,
                                                  String keyword,
                                                  String materialId,
                                                  String fragmentType,
                                                  String anchorType,
                                                  String sortDirection,
                                                  int limit) {
        return indexed.values().stream()
                .filter(item -> item.projectId().equals(projectId))
                .filter(item -> keyword == null || keyword.isBlank()
                        || item.snippet().contains(keyword)
                        || item.locationLabel().contains(keyword))
                .filter(item -> materialId == null || materialId.isBlank() || item.materialId().equals(materialId))
                .filter(item -> fragmentType == null || fragmentType.isBlank() || item.fragmentType().equals(fragmentType))
                .filter(item -> anchorType == null || anchorType.isBlank() || item.anchorType().equals(anchorType))
                .sorted((left, right) -> {
                    int direction = "ASC".equalsIgnoreCase(sortDirection) ? 1 : -1;
                    if (left.createdAt() == null && right.createdAt() == null) {
                        return 0;
                    }
                    if (left.createdAt() == null) {
                        return -direction;
                    }
                    if (right.createdAt() == null) {
                        return direction;
                    }
                    return left.createdAt().compareTo(right.createdAt()) * direction;
                })
                .limit(limit <= 0 ? 100 : limit)
                .toList();
    }
}
