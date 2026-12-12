package com.teachingagent.infra.adapter;

import co.elastic.clients.elasticsearch.ElasticsearchClient;
import co.elastic.clients.elasticsearch._types.FieldValue;
import co.elastic.clients.elasticsearch._types.SortOrder;
import co.elastic.clients.elasticsearch._types.mapping.Property;
import co.elastic.clients.elasticsearch._types.query_dsl.Query;
import co.elastic.clients.elasticsearch.core.BulkRequest;
import co.elastic.clients.elasticsearch.core.SearchResponse;
import co.elastic.clients.json.jackson.JacksonJsonpMapper;
import co.elastic.clients.transport.rest_client.RestClientTransport;
import org.elasticsearch.client.RestClient;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import jakarta.annotation.PreDestroy;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Collectors;

@Component
@ConditionalOnProperty(name = "app.providers.search", havingValue = "elasticsearch")
public class ElasticsearchSearchAdapter implements SearchAdapter {

    private static final Logger log = LoggerFactory.getLogger(ElasticsearchSearchAdapter.class);
    private static final int DEFAULT_SEARCH_SIZE = 100;
    private static final int FALLBACK_INDEX_MAX_SIZE = 5000;

    private final String endpoint;
    private final String indexName;
    private final HttpClient httpClient = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();
    private final Map<String, FragmentDocument> fallbackIndex = Collections.synchronizedMap(new LinkedHashMap<>(16, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, FragmentDocument> eldest) {
            return size() > FALLBACK_INDEX_MAX_SIZE;
        }
    });
    private final AtomicBoolean indexInitialized = new AtomicBoolean(false);
    private final RestClient restClient;
    private final ElasticsearchClient elasticsearchClient;

    public ElasticsearchSearchAdapter(
            @Value("${app.elasticsearch.endpoint:http://localhost:9200}") String endpoint,
            @Value("${app.elasticsearch.index.fragments:teachingagent_fragments}") String indexName) {
        this.endpoint = endpoint;
        this.indexName = indexName;
        this.restClient = RestClient.builder(org.apache.http.HttpHost.create(endpoint)).build();
        this.elasticsearchClient = new ElasticsearchClient(
                new RestClientTransport(this.restClient, new JacksonJsonpMapper())
        );
    }

    @Override
    public boolean isHealthy() {
        try {
            HttpRequest request = HttpRequest.newBuilder().uri(URI.create(endpoint + "/_cluster/health")).timeout(Duration.ofSeconds(2)).GET().build();
            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            return response.statusCode() >= 200 && response.statusCode() < 300;
        } catch (Exception ex) {
            return false;
        }
    }

    @Override
    public void indexFragment(FragmentDocument fragmentDocument) {
        fallbackIndex.put(fragmentDocument.id(), fragmentDocument);
        try {
            ensureIndexExists();
            elasticsearchClient.index(request -> request
                    .index(indexName)
                    .id(fragmentDocument.id())
                    .document(EsFragmentDocument.from(fragmentDocument))
            );
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to index fragment into Elasticsearch: " + fragmentDocument.id(), ex);
        }
    }

    public void indexFragments(Collection<FragmentDocument> fragmentDocuments) {
        if (fragmentDocuments == null || fragmentDocuments.isEmpty()) {
            return;
        }
        fragmentDocuments.forEach(doc -> fallbackIndex.put(doc.id(), doc));
        try {
            ensureIndexExists();
            BulkRequest.Builder bulk = new BulkRequest.Builder();
            for (FragmentDocument doc : fragmentDocuments) {
                if (doc == null || doc.id() == null || doc.id().isBlank()) {
                    continue;
                }
                bulk.operations(operation -> operation.index(index -> index
                        .index(indexName)
                        .id(doc.id())
                        .document(EsFragmentDocument.from(doc))
                ));
            }
            if (bulk.build().operations().isEmpty()) {
                return;
            }
            elasticsearchClient.bulk(bulk.build());
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to bulk index fragments into Elasticsearch", ex);
        }
    }

    @Override
    public List<FragmentDocument> searchFragments(String projectId,
                                                  String keyword,
                                                  String materialId,
                                                  String fragmentType,
                                                  String anchorType,
                                                  String sortDirection,
                                                  int limit) {
        int normalizedLimit = limit <= 0 ? DEFAULT_SEARCH_SIZE : Math.min(limit, 500);
        SortOrder createdAtOrder = "ASC".equalsIgnoreCase(sortDirection) ? SortOrder.Asc : SortOrder.Desc;
        try {
            ensureIndexExists();
            SearchResponse<EsFragmentDocument> response = elasticsearchClient.search(request -> request
                            .index(indexName)
                            .from(0)
                            .size(normalizedLimit)
                            .query(buildQuery(projectId, keyword, materialId, fragmentType, anchorType))
                            .sort(sort -> sort.score(score -> score.order(SortOrder.Desc)))
                            .sort(sort -> sort.field(field -> field.field("score").order(SortOrder.Desc)))
                            .sort(sort -> sort.field(field -> field.field("createdAt").order(createdAtOrder))),
                    EsFragmentDocument.class
            );
            return response.hits().hits().stream()
                    .map(hit -> hit.source())
                    .filter(Objects::nonNull)
                    .map(EsFragmentDocument::toFragmentDocument)
                    .toList();
        } catch (Exception ex) {
            log.warn("Elasticsearch search failed, falling back to in-memory index", ex);
            return fallbackIndex.values().stream()
                    .filter(item -> item.projectId().equals(projectId))
                    .filter(item -> keyword == null || keyword.isBlank()
                            || containsIgnoreCase(item.snippet(), keyword)
                            || containsIgnoreCase(item.locationLabel(), keyword)
                            || containsIgnoreCase(item.materialTitle(), keyword))
                    .filter(item -> materialId == null || materialId.isBlank() || item.materialId().equals(materialId))
                    .filter(item -> fragmentType == null || fragmentType.isBlank() || item.fragmentType().equals(fragmentType))
                    .filter(item -> anchorType == null || anchorType.isBlank() || item.anchorType().equals(anchorType))
                    .sorted((left, right) -> {
                        double leftScore = left.score() == null ? 0D : left.score();
                        double rightScore = right.score() == null ? 0D : right.score();
                        int scoreCompare = Double.compare(rightScore, leftScore);
                        if (scoreCompare != 0) {
                            return scoreCompare;
                        }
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
                    .limit(normalizedLimit)
                    .toList();
        }
    }

    public void deleteFragments(Collection<String> fragmentIds) {
        if (fragmentIds == null || fragmentIds.isEmpty()) {
            return;
        }
        fragmentIds.forEach(fallbackIndex::remove);
        try {
            ensureIndexExists();
            BulkRequest.Builder bulk = new BulkRequest.Builder();
            fragmentIds.stream()
                    .filter(Objects::nonNull)
                    .filter(id -> !id.isBlank())
                    .forEach(id -> bulk.operations(operation -> operation.delete(delete -> delete.index(indexName).id(id))));
            if (bulk.build().operations().isEmpty()) {
                return;
            }
            elasticsearchClient.bulk(bulk.build());
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to delete fragments from Elasticsearch", ex);
        }
    }

    public void deleteFragmentsByProjectAndMaterialIds(String projectId, Collection<String> materialIds) {
        if (projectId == null || projectId.isBlank() || materialIds == null || materialIds.isEmpty()) {
            return;
        }
        List<String> normalizedMaterialIds = materialIds.stream()
                .filter(Objects::nonNull)
                .map(String::trim)
                .filter(id -> !id.isBlank())
                .distinct()
                .toList();
        if (normalizedMaterialIds.isEmpty()) {
            return;
        }
        fallbackIndex.entrySet().removeIf(entry -> projectId.equals(entry.getValue().projectId())
                && normalizedMaterialIds.contains(entry.getValue().materialId()));
        try {
            ensureIndexExists();
            elasticsearchClient.deleteByQuery(request -> request
                    .index(indexName)
                    .query(buildProjectMaterialQuery(projectId, normalizedMaterialIds))
                    .refresh(true)
            );
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to delete fragments from Elasticsearch by material scope", ex);
        }
    }

    @PreDestroy
    public void close() {
        try {
            restClient.close();
        } catch (IOException ex) {
            log.warn("Failed to close Elasticsearch RestClient", ex);
        }
    }

    private Query buildQuery(String projectId, String keyword, String materialId, String fragmentType, String anchorType) {
        List<Query> mustQueries = new ArrayList<>();
        List<Query> filterQueries = new ArrayList<>();

        if (keyword != null && !keyword.isBlank()) {
            mustQueries.add(Query.of(query -> query.multiMatch(multiMatch -> multiMatch
                    .query(keyword)
                    .fields("snippet^3", "locationLabel^2", "materialTitle^2")
            )));
        }

        filterQueries.add(termQuery("projectId", projectId));
        if (materialId != null && !materialId.isBlank()) {
            filterQueries.add(termQuery("materialId", materialId));
        }
        if (fragmentType != null && !fragmentType.isBlank()) {
            filterQueries.add(termQuery("fragmentType", fragmentType));
        }
        if (anchorType != null && !anchorType.isBlank()) {
            filterQueries.add(termQuery("anchorType", anchorType));
        }

        return Query.of(query -> query.bool(bool -> bool
                .must(mustQueries)
                .filter(filterQueries)
        ));
    }

    private Query termQuery(String field, String value) {
        return Query.of(query -> query.term(term -> term.field(field).value(FieldValue.of(value))));
    }

    private Query termsQuery(String field, Collection<String> values) {
        List<FieldValue> fieldValues = values.stream()
                .map(FieldValue::of)
                .collect(Collectors.toList());
        return Query.of(query -> query.terms(terms -> terms
                .field(field)
                .terms(lookup -> lookup.value(fieldValues))
        ));
    }

    private Query buildProjectMaterialQuery(String projectId, Collection<String> materialIds) {
        return Query.of(query -> query.bool(bool -> bool
                .filter(termQuery("projectId", projectId))
                .filter(termsQuery("materialId", materialIds))
        ));
    }

    private void ensureIndexExists() throws IOException {
        if (indexInitialized.get()) {
            return;
        }
        synchronized (indexInitialized) {
            if (indexInitialized.get()) {
                return;
            }
            boolean exists = elasticsearchClient.indices().exists(request -> request.index(indexName)).value();
            if (!exists) {
                elasticsearchClient.indices().create(request -> request
                        .index(indexName)
                        .mappings(mapping -> mapping
                                .properties("id", Property.of(property -> property.keyword(keyword -> keyword)))
                                .properties("projectId", Property.of(property -> property.keyword(keyword -> keyword)))
                                .properties("materialId", Property.of(property -> property.keyword(keyword -> keyword)))
                                .properties("materialTitle", Property.of(property -> property.text(text -> text)))
                                .properties("fragmentType", Property.of(property -> property.keyword(keyword -> keyword)))
                                .properties("anchorType", Property.of(property -> property.keyword(keyword -> keyword)))
                                .properties("locationLabel", Property.of(property -> property.text(text -> text)))
                                .properties("snippet", Property.of(property -> property.text(text -> text)))
                                .properties("score", Property.of(property -> property.double_(number -> number)))
                                .properties("createdAt", Property.of(property -> property.date(date -> date)))
                        )
                );
            }
            indexInitialized.set(true);
        }
    }

    private boolean containsIgnoreCase(String value, String keyword) {
        if (value == null || keyword == null) {
            return false;
        }
        return value.toLowerCase().contains(keyword.toLowerCase());
    }

    private record EsFragmentDocument(
            String id,
            String projectId,
            String materialId,
            String materialTitle,
            String fragmentType,
            String anchorType,
            String locationLabel,
            String snippet,
            Double score,
            String createdAt
    ) {
        private static EsFragmentDocument from(FragmentDocument document) {
            return new EsFragmentDocument(
                    document.id(),
                    document.projectId(),
                    document.materialId(),
                    document.materialTitle(),
                    document.fragmentType(),
                    document.anchorType(),
                    document.locationLabel(),
                    document.snippet(),
                    document.score(),
                    document.createdAt() == null ? null : document.createdAt().toString()
            );
        }

        private FragmentDocument toFragmentDocument() {
            return new FragmentDocument(
                    id,
                    projectId,
                    materialId,
                    materialTitle,
                    fragmentType,
                    anchorType,
                    locationLabel,
                    snippet,
                    score,
                    parseCreatedAt(createdAt)
            );
        }

        private OffsetDateTime parseCreatedAt(String value) {
            if (value == null || value.isBlank()) {
                return null;
            }
            try {
                return OffsetDateTime.parse(value);
            } catch (DateTimeParseException ex) {
                return null;
            }
        }
    }
}
