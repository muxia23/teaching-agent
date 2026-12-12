package com.teachingagent.ai.provider;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.teachingagent.ai.dto.AiAnimationGenerateRequest;
import com.teachingagent.ai.dto.AiAnimationGenerateResponse;
import com.teachingagent.ai.dto.AiCoursewareGenerateRequest;
import com.teachingagent.ai.dto.AiSlideContentRequest;
import com.teachingagent.ai.dto.AiSlideContentResponse;
import com.teachingagent.ai.dto.AiSlideOutlineResponse;
import com.teachingagent.ai.dto.AiGameGenerateRequest;
import com.teachingagent.ai.dto.AiGameGenerateResponse;
import com.teachingagent.ai.dto.AiSemesterPlanRequest;
import com.teachingagent.ai.dto.AiSemesterPlanResponse;
import com.teachingagent.ai.dto.AiUnderstandingRequest;
import com.teachingagent.ai.dto.AiUnderstandingResult;
import com.teachingagent.common.trace.TraceIdContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.util.StreamUtils;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.net.ConnectException;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Locale;

@Component
@ConditionalOnProperty(prefix = "app.providers", name = "ai", havingValue = "remote")
public class RemoteAiGenerationProvider implements AiGenerationProvider {

    private static final Logger log = LoggerFactory.getLogger(RemoteAiGenerationProvider.class);
    private static final String MISCONFIGURED = "AI_REMOTE_MISCONFIGURED";
    private static final String UNREACHABLE = "AI_REMOTE_UNREACHABLE";
    private static final String TIMEOUT = "AI_REMOTE_TIMEOUT";
    private static final String EMPTY_RESPONSE = "AI_REMOTE_EMPTY_RESPONSE";
    private static final String INVALID_RESPONSE = "AI_REMOTE_INVALID_RESPONSE";
    private static final String UPSTREAM_ERROR = "AI_REMOTE_UPSTREAM_ERROR";

    private final RestClient restClient;
    private final ObjectMapper objectMapper;
    private final String baseUrl;
    private final String apiKey;
    private final int timeoutMs;
    private final int connectTimeoutMs;
    private final int readTimeoutMs;

    public RemoteAiGenerationProvider(@Value("${app.ai.base-url:}") String baseUrl,
                                      @Value("${app.ai.api-key:}") String apiKey,
                                      @Value("${app.ai.timeout-ms:30000}") int timeoutMs,
                                      @Value("${app.ai.connect-timeout-ms:5000}") int connectTimeoutMs,
                                      @Value("${app.ai.read-timeout-ms:30000}") int readTimeoutMs,
                                      ObjectMapper objectMapper) {
        this.baseUrl = normalizeBaseUrl(baseUrl);
        this.apiKey = apiKey;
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
    public AiUnderstandingResult understand(AiUnderstandingRequest request) {
        return post(
                "/understand",
                request,
                AiUnderstandingResult.class,
                (code, message, warnings) -> new AiUnderstandingResult(false, null, null, warnings, code, message)
        );
    }

    @Override
    public AiSlideOutlineResponse generateSlideOutline(AiCoursewareGenerateRequest request) {
        return post(
                "/slide-outline",
                request,
                AiSlideOutlineResponse.class,
                (code, message, warnings) -> new AiSlideOutlineResponse(false, null, null, warnings, code, message)
        );
    }

    @Override
    public AiSemesterPlanResponse generateSemesterPlan(AiSemesterPlanRequest request) {
        return post(
                "/semester-plan",
                request,
                AiSemesterPlanResponse.class,
                (code, message, warnings) -> new AiSemesterPlanResponse(false, null, warnings, code, message)
        );
    }

    @Override
    public AiSlideContentResponse generateSlideContent(AiSlideContentRequest request) {
        return post(
                "/slide-content",
                request,
                AiSlideContentResponse.class,
                (code, message, warnings) -> new AiSlideContentResponse(false, null, warnings, code, message)
        );
    }

    @Override
    public AiGameGenerateResponse generateGame(AiGameGenerateRequest request) {
        return post(
                "/game",
                request,
                AiGameGenerateResponse.class,
                (code, message, warnings) -> new AiGameGenerateResponse(false, null, null, warnings, code, message)
        );
    }

    @Override
    public AiAnimationGenerateResponse generateAnimation(AiAnimationGenerateRequest request) {
        return post(
                "/animation",
                request,
                AiAnimationGenerateResponse.class,
                (code, message, warnings) -> new AiAnimationGenerateResponse(false, null, null, warnings, code, message)
        );
    }

    @Override
    public String provider() {
        return "remote";
    }

    @Override
    public AiProviderHealth health() {
        if (!configured()) {
            return new AiProviderHealth(
                    "MISSING_CONFIGURATION",
                    false,
                    false,
                    joinPath("/health"),
                    null,
                    "AI remote provider requires app.ai.base-url and app.ai.api-key"
            );
        }
        String endpoint = joinPath("/health");
        String traceId = TraceIdContext.get();
        long startedAt = System.nanoTime();
        try {
            String body = restClient.get()
                    .uri(endpoint)
                    .headers(headers -> applyCommonHeaders(headers, traceId))
                    .retrieve()
                    .onStatus(httpStatusCode -> httpStatusCode.isError(), (req, res) -> {
                        String responseBody = readBody(res);
                        throw new RemoteAiHttpException(
                                res.getStatusCode().value(),
                                summarizeRemoteError(responseBody)
                        );
                    })
                    .body(String.class);
            long elapsedMs = elapsedMs(startedAt);
            if (body == null || body.isBlank()) {
                log.warn("AI remote health invalid response endpoint={} status={} elapsedMs={} traceId={} reason=empty-body",
                        endpoint, 200, elapsedMs, traceId);
                return new AiProviderHealth("INVALID_RESPONSE", true, false, endpoint, 200, "health endpoint returned empty body");
            }
            try {
                objectMapper.readTree(body);
            } catch (JsonProcessingException ex) {
                log.warn("AI remote health invalid response endpoint={} status={} elapsedMs={} traceId={} reason={}",
                        endpoint, 200, elapsedMs, traceId, ex.getOriginalMessage());
                return new AiProviderHealth("INVALID_RESPONSE", true, false, endpoint, 200, "health endpoint returned non-json body");
            }
            log.info("AI remote health ready endpoint={} status={} elapsedMs={} traceId={}",
                    endpoint, 200, elapsedMs, traceId);
            return new AiProviderHealth("READY", true, true, endpoint, 200, "remote AI health endpoint responded with JSON");
        } catch (RemoteAiHttpException ex) {
            long elapsedMs = elapsedMs(startedAt);
            if (ex.httpStatus == 404 || ex.httpStatus == 405) {
                log.info("AI remote health configured endpoint={} status={} elapsedMs={} traceId={} reason={}",
                        endpoint, ex.httpStatus, elapsedMs, traceId, ex.getMessage());
                return new AiProviderHealth("CONFIGURED", true, false, endpoint, ex.httpStatus,
                        "remote AI reachable but /health is not implemented");
            }
            log.warn("AI remote health unreachable endpoint={} status={} elapsedMs={} traceId={} reason={}",
                    endpoint, ex.httpStatus, elapsedMs, traceId, ex.getMessage());
            return new AiProviderHealth("UNREACHABLE", true, false, endpoint, ex.httpStatus,
                    "health endpoint returned " + ex.httpStatus + ": " + ex.getMessage());
        } catch (ResourceAccessException ex) {
            long elapsedMs = elapsedMs(startedAt);
            String detail = summarizeTransportError(ex);
            String status = isTimeout(ex) ? "TIMEOUT" : "UNREACHABLE";
            log.warn("AI remote health failed endpoint={} elapsedMs={} traceId={} status={} reason={}",
                    endpoint, elapsedMs, traceId, status, detail);
            return new AiProviderHealth(status, true, false, endpoint, null, detail);
        } catch (RestClientException ex) {
            long elapsedMs = elapsedMs(startedAt);
            String status = isTimeout(ex) ? "TIMEOUT" : "INVALID_RESPONSE";
            String detail = isTimeout(ex)
                    ? "AI remote request timed out after %d ms".formatted(readTimeoutMs)
                    : safeMessage(ex);
            log.warn("AI remote health invalid endpoint={} elapsedMs={} traceId={} status={} reason={}",
                    endpoint, elapsedMs, traceId, status, detail);
            return new AiProviderHealth(status, true, false, endpoint, null, detail);
        }
    }

    public boolean configured() {
        return hasText(baseUrl) && hasText(apiKey);
    }

    private <Req, Resp> Resp post(String path,
                                  Req request,
                                  Class<Resp> responseType,
                                  FailureFactory<Resp> failureFactory) {
        if (!configured()) {
            return failureFactory.create(
                    MISCONFIGURED,
                    "AI remote provider requires app.ai.base-url and app.ai.api-key",
                    List.of("remote provider selected but configuration is incomplete")
            );
        }
        String endpoint = joinPath(path);
        String traceId = TraceIdContext.get();
        long startedAt = System.nanoTime();
        try {
            String body = restClient.post()
                    .uri(endpoint)
                    .headers(headers -> applyCommonHeaders(headers, traceId))
                    .body(request)
                    .retrieve()
                    .onStatus(httpStatusCode -> httpStatusCode.isError(), (req, res) -> {
                        String responseBody = readBody(res);
                        throw new RemoteAiHttpException(
                                res.getStatusCode().value(),
                                summarizeRemoteError(responseBody)
                        );
                    })
                    .body(String.class);
            long elapsedMs = elapsedMs(startedAt);
            if (body == null || body.isBlank()) {
                log.warn("AI remote request empty endpoint={} elapsedMs={} traceId={}",
                        endpoint, elapsedMs, traceId);
                return failureFactory.create(
                        EMPTY_RESPONSE,
                        "AI remote provider returned empty response body",
                        requestWarnings(endpoint, elapsedMs)
                );
            }
            Resp response;
            try {
                response = objectMapper.readValue(body, responseType);
            } catch (JsonProcessingException ex) {
                log.warn("AI remote request invalid endpoint={} elapsedMs={} traceId={} reason={}",
                        endpoint, elapsedMs, traceId, ex.getOriginalMessage());
                return failureFactory.create(
                        INVALID_RESPONSE,
                        "AI remote provider returned invalid JSON response",
                        requestWarnings(endpoint, elapsedMs)
                );
            }
            log.info("AI remote request succeeded endpoint={} status={} elapsedMs={} traceId={}",
                    endpoint, 200, elapsedMs, traceId);
            return response;
        } catch (RemoteAiHttpException ex) {
            long elapsedMs = elapsedMs(startedAt);
            log.warn("AI remote request failed endpoint={} status={} elapsedMs={} traceId={} reason={}",
                    endpoint, ex.httpStatus, elapsedMs, traceId, ex.getMessage());
            return failureFactory.create(
                    UPSTREAM_ERROR,
                    "AI remote provider returned HTTP " + ex.httpStatus + ": " + ex.getMessage(),
                    requestWarnings(endpoint, elapsedMs)
            );
        } catch (ResourceAccessException ex) {
            long elapsedMs = elapsedMs(startedAt);
            String errorCode = isTimeout(ex) ? TIMEOUT : UNREACHABLE;
            String detail = summarizeTransportError(ex);
            log.warn("AI remote transport failure endpoint={} elapsedMs={} traceId={} errorCode={} reason={}",
                    endpoint, elapsedMs, traceId, errorCode, detail);
            return failureFactory.create(errorCode, detail, requestWarnings(endpoint, elapsedMs));
        } catch (RestClientException ex) {
            long elapsedMs = elapsedMs(startedAt);
            String errorCode = isTimeout(ex) ? TIMEOUT : INVALID_RESPONSE;
            String detail = isTimeout(ex)
                    ? "AI remote request timed out after %d ms".formatted(readTimeoutMs)
                    : "AI remote provider returned invalid response: " + safeMessage(ex);
            log.warn("AI remote request invalid endpoint={} elapsedMs={} traceId={} errorCode={} reason={}",
                    endpoint, elapsedMs, traceId, errorCode, detail);
            return failureFactory.create(
                    errorCode,
                    detail,
                    requestWarnings(endpoint, elapsedMs)
            );
        }
    }

    private void applyCommonHeaders(HttpHeaders headers, String traceId) {
        headers.setBearerAuth(apiKey);
        if (hasText(traceId)) {
            headers.set("X-Trace-Id", traceId);
            headers.set("X-Request-Id", traceId);
        }
    }

    private List<String> requestWarnings(String endpoint, long elapsedMs) {
        return List.of(
                "provider=remote",
                "endpoint=" + endpoint,
                "elapsedMs=" + elapsedMs,
                "timeoutMs=" + timeoutMs
        );
    }

    private String summarizeRemoteError(String body) {
        if (!hasText(body)) {
            return "empty upstream error body";
        }
        try {
            JsonNode root = objectMapper.readTree(body);
            String value = firstText(root, "errorMessage", "message", "detail", "summary", "error");
            if (hasText(value)) {
                return truncate(value);
            }
        } catch (Exception ignored) {
            // Fallback to text trimming.
        }
        return truncate(body.replaceAll("\\s+", " ").trim());
    }

    private String firstText(JsonNode node, String... fields) {
        if (node == null) {
            return null;
        }
        for (String field : fields) {
            JsonNode value = node.get(field);
            if (value != null && !value.isNull()) {
                String text = value.asText();
                if (hasText(text)) {
                    return text;
                }
            }
        }
        return null;
    }

    private String summarizeTransportError(ResourceAccessException ex) {
        if (isTimeout(ex)) {
            return "AI remote request timed out after %d ms".formatted(readTimeoutMs);
        }
        Throwable root = rootCause(ex);
        if (root instanceof ConnectException) {
            return "AI remote provider is unreachable: " + truncate(root.getMessage());
        }
        return "AI remote provider is unreachable: " + truncate(safeMessage(root));
    }

    private boolean isTimeout(Throwable throwable) {
        Throwable root = rootCause(throwable);
        String message = safeMessage(root).toLowerCase(Locale.ROOT);
        return root instanceof SocketTimeoutException || message.contains("timed out");
    }

    private Throwable rootCause(Throwable throwable) {
        Throwable current = throwable;
        while (current.getCause() != null && current.getCause() != current) {
            current = current.getCause();
        }
        return current;
    }

    private String readBody(org.springframework.http.client.ClientHttpResponse response) throws IOException {
        return StreamUtils.copyToString(response.getBody(), StandardCharsets.UTF_8);
    }

    private String safeMessage(Throwable throwable) {
        if (throwable == null || throwable.getMessage() == null || throwable.getMessage().isBlank()) {
            return throwable == null ? "unknown error" : throwable.getClass().getSimpleName();
        }
        return throwable.getMessage();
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

    private String truncate(String value) {
        if (!hasText(value)) {
            return value;
        }
        return value.length() <= 200 ? value : value.substring(0, 200) + "...";
    }

    @FunctionalInterface
    private interface FailureFactory<T> {
        T create(String errorCode, String errorMessage, List<String> warnings);
    }

    private static final class RemoteAiHttpException extends RuntimeException {
        private final int httpStatus;

        private RemoteAiHttpException(int httpStatus, String message) {
            super(message);
            this.httpStatus = httpStatus;
        }
    }
}
