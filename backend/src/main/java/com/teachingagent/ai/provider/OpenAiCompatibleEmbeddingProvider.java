package com.teachingagent.ai.provider;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.teachingagent.common.error.ErrorCode;
import com.teachingagent.common.exception.AppException;
import com.teachingagent.common.trace.TraceIdContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.net.SocketTimeoutException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@Component
@ConditionalOnProperty(prefix = "app.providers", name = "embedding", havingValue = "openai-compatible")
public class OpenAiCompatibleEmbeddingProvider implements EmbeddingProvider {

    private static final Logger log = LoggerFactory.getLogger(OpenAiCompatibleEmbeddingProvider.class);
    private static final String MISCONFIGURED = "EMBEDDING_OPENAI_COMPAT_MISCONFIGURED";
    private static final String UNREACHABLE = "EMBEDDING_OPENAI_COMPAT_UNREACHABLE";
    private static final String TIMEOUT = "EMBEDDING_OPENAI_COMPAT_TIMEOUT";
    private static final String INVALID_RESPONSE = "EMBEDDING_OPENAI_COMPAT_INVALID_RESPONSE";

    private final RestClient restClient;
    private final ObjectMapper objectMapper;
    private final String baseUrl;
    private final String apiKey;
    private final String model;
    private final int dims;
    private final int timeoutMs;
    private final int connectTimeoutMs;
    private final int readTimeoutMs;

    public OpenAiCompatibleEmbeddingProvider(
            @Value("${app.embedding.base-url:}") String baseUrl,
            @Value("${app.embedding.api-key:}") String apiKey,
            @Value("${app.embedding.model:text-embedding-3-small}") String model,
            @Value("${app.embedding.dims:1536}") int dims,
            @Value("${app.embedding.timeout-ms:30000}") int timeoutMs,
            @Value("${app.embedding.connect-timeout-ms:5000}") int connectTimeoutMs,
            @Value("${app.embedding.read-timeout-ms:30000}") int readTimeoutMs,
            ObjectMapper objectMapper) {
        this.baseUrl = normalizeBaseUrl(baseUrl);
        this.apiKey = apiKey;
        this.model = model == null ? null : model.trim();
        this.dims = Math.max(1, dims);
        this.timeoutMs = positive(timeoutMs, 30000);
        this.connectTimeoutMs = boundedTimeout(connectTimeoutMs, this.timeoutMs, 5000);
        this.readTimeoutMs = boundedTimeout(readTimeoutMs, this.timeoutMs, this.timeoutMs);
        this.objectMapper = objectMapper;
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(Duration.ofMillis(this.connectTimeoutMs));
        requestFactory.setReadTimeout(Duration.ofMillis(this.readTimeoutMs));
        this.restClient = RestClient.builder()
                .requestFactory(requestFactory)
                .messageConverters(Utf8Text.converters())
                .defaultHeader(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
                .defaultHeader(HttpHeaders.ACCEPT, MediaType.APPLICATION_JSON_VALUE)
                .build();
    }

    @Override
    public List<Float> embed(String text) {
        List<List<Float>> results = embed(List.of(text));
        if (results.isEmpty()) {
            throw new AppException(ErrorCode.SERVICE_UNAVAILABLE, "Embedding provider returned empty result");
        }
        return results.get(0);
    }

    @Override
    public List<List<Float>> embed(List<String> texts) {
        if (!configured()) {
            throw new AppException(ErrorCode.SERVICE_UNAVAILABLE,
                    "OpenAI compatible embedding provider requires app.embedding.base-url, app.embedding.api-key and app.embedding.model");
        }
        String endpoint = joinPath("/embeddings");
        String traceId = TraceIdContext.get();
        long startedAt = System.nanoTime();
        try {
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("model", model);
            payload.put("input", texts);

            String body = restClient.post()
                    .uri(endpoint)
                    .headers(headers -> applyCommonHeaders(headers, traceId))
                    .body(payload)
                    .retrieve()
                    .body(String.class);

            long elapsedMs = elapsedMs(startedAt);
            if (body == null || body.isBlank()) {
                log.warn("Embedding provider returned empty response endpoint={} elapsedMs={} traceId={}",
                        endpoint, elapsedMs, traceId);
                throw new AppException(ErrorCode.SERVICE_UNAVAILABLE, "Embedding provider returned empty response");
            }

            List<List<Float>> embeddings = extractEmbeddings(body, texts.size());
            log.info("Embedding request succeeded endpoint={} elapsedMs={} traceId={} model={} batchSize={}",
                    endpoint, elapsedMs, traceId, model, texts.size());
            return embeddings;
        } catch (ResourceAccessException ex) {
            String detail = isTimeout(ex)
                    ? "Embedding request timed out after %d ms".formatted(readTimeoutMs)
                    : "Embedding provider is unreachable: " + safeMessage(rootCause(ex));
            log.warn("Embedding transport failure endpoint={} traceId={} reason={}", endpoint, traceId, detail);
            throw new AppException(ErrorCode.SERVICE_UNAVAILABLE, detail);
        } catch (RestClientException ex) {
            String detail = isTimeout(ex)
                    ? "Embedding request timed out after %d ms".formatted(readTimeoutMs)
                    : "Embedding provider returned invalid response: " + safeMessage(ex);
            log.warn("Embedding request invalid endpoint={} traceId={} reason={}", endpoint, traceId, detail);
            throw new AppException(ErrorCode.SERVICE_UNAVAILABLE, detail);
        } catch (Exception ex) {
            log.warn("Embedding request failed endpoint={} traceId={} reason={}", endpoint, traceId, safeMessage(ex));
            throw new AppException(ErrorCode.SERVICE_UNAVAILABLE, "Embedding request failed: " + safeMessage(ex));
        }
    }

    @Override
    public String provider() {
        return "openai-compatible";
    }

    @Override
    public boolean configured() {
        return hasText(baseUrl) && hasText(apiKey) && hasText(model);
    }

    private List<List<Float>> extractEmbeddings(String body, int expectedCount) {
        try {
            JsonNode root = objectMapper.readTree(body);
            JsonNode data = root.path("data");
            if (!data.isArray()) {
                throw new AppException(ErrorCode.SERVICE_UNAVAILABLE, "Embedding provider returned invalid data field");
            }
            List<List<Float>> embeddings = new ArrayList<>();
            for (JsonNode item : data) {
                JsonNode embeddingNode = item.path("embedding");
                if (!embeddingNode.isArray()) {
                    throw new AppException(ErrorCode.SERVICE_UNAVAILABLE, "Embedding provider returned invalid embedding array");
                }
                List<Float> vector = new ArrayList<>();
                for (JsonNode value : embeddingNode) {
                    vector.add((float) value.asDouble());
                }
                if (vector.size() != dims) {
                    log.warn("Embedding dimension mismatch expected={} actual={}", dims, vector.size());
                }
                embeddings.add(vector);
            }
            if (embeddings.size() != expectedCount) {
                log.warn("Embedding count mismatch expected={} actual={}", expectedCount, embeddings.size());
            }
            return embeddings;
        } catch (Exception ex) {
            throw new AppException(ErrorCode.SERVICE_UNAVAILABLE, "Failed to parse embedding response: " + safeMessage(ex));
        }
    }

    private void applyCommonHeaders(HttpHeaders headers, String traceId) {
        headers.setBearerAuth(apiKey);
        if (hasText(traceId)) {
            headers.set("X-Trace-Id", traceId);
            headers.set("X-Request-Id", traceId);
        }
    }

    private String joinPath(String path) {
        if (!hasText(baseUrl)) {
            return path;
        }
        if (path == null || path.isBlank()) {
            return baseUrl;
        }
        if (path.startsWith("/")) {
            return baseUrl + path;
        }
        return baseUrl + "/" + path;
    }

    private String normalizeBaseUrl(String baseUrl) {
        if (!hasText(baseUrl)) {
            return baseUrl;
        }
        String trimmed = baseUrl.trim();
        while (trimmed.endsWith("/")) {
            trimmed = trimmed.substring(0, trimmed.length() - 1);
        }
        return trimmed;
    }

    private int boundedTimeout(int configured, int upperBound, int fallback) {
        int normalized = positive(configured, fallback);
        return upperBound > 0 ? Math.min(normalized, upperBound) : normalized;
    }

    private int positive(int value, int fallback) {
        return value > 0 ? value : fallback;
    }

    private boolean hasText(String value) {
        return value != null && !value.isBlank();
    }

    private long elapsedMs(long startedAt) {
        return Duration.ofNanos(System.nanoTime() - startedAt).toMillis();
    }

    private boolean isTimeout(Throwable throwable) {
        Throwable root = rootCause(throwable);
        String message = safeMessage(root).toLowerCase(Locale.ROOT);
        return root instanceof SocketTimeoutException || message.contains("timed out") || message.contains("timeout");
    }

    private Throwable rootCause(Throwable throwable) {
        Throwable current = throwable;
        while (current.getCause() != null && current.getCause() != current) {
            current = current.getCause();
        }
        return current;
    }

    private String safeMessage(Throwable throwable) {
        if (throwable == null || throwable.getMessage() == null || throwable.getMessage().isBlank()) {
            return throwable == null ? "unknown error" : throwable.getClass().getSimpleName();
        }
        return throwable.getMessage();
    }
}
