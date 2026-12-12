package com.teachingagent.infra.adapter;

import java.time.OffsetDateTime;
import java.util.List;

public interface SearchAdapter {
    boolean isHealthy();

    void indexFragment(FragmentDocument fragmentDocument);

    default List<FragmentDocument> searchFragments(String projectId,
                                                   String keyword,
                                                   String materialId,
                                                   String fragmentType,
                                                   String anchorType) {
        return searchFragments(projectId, keyword, materialId, fragmentType, anchorType, "DESC", 100);
    }

    List<FragmentDocument> searchFragments(String projectId,
                                           String keyword,
                                           String materialId,
                                           String fragmentType,
                                           String anchorType,
                                           String sortDirection,
                                           int limit);

    record FragmentDocument(
            String id,
            String projectId,
            String materialId,
            String materialTitle,
            String fragmentType,
            String anchorType,
            String locationLabel,
            String snippet,
            Double score,
            OffsetDateTime createdAt
    ) {
    }
}
