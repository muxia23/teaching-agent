package com.teachingagent.generation.renderer.pptmaster;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.teachingagent.common.error.ErrorCode;
import com.teachingagent.common.exception.AppException;
import com.teachingagent.common.exception.ServiceUnreachableException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;

/**
 * HTTP client for pptmaster-service (template composition, checks and PPTX export).
 */
@Component
public class PptMasterClient {

    public static final String TEMPLATE = "maynooth-light";
    static final String UNREACHABLE_MESSAGE = "PPT 转换服务不可达";
    private static final Logger log = LoggerFactory.getLogger(PptMasterClient.class);
    private static final int CHECK_ATTEMPTS = 3;

    private final RestClient restClient;
    private final ObjectMapper objectMapper;
    private final boolean enabled;
    private final String baseUrl;
    private final long pollIntervalMs;
    private final long pollMaxMs;

    public PptMasterClient(@Value("${app.pptmaster.base-url:http://localhost:8097}") String baseUrl,
                           @Value("${app.pptmaster.token:}") String token,
                           @Value("${app.pptmaster.connect-timeout-ms:5000}") int connectTimeoutMs,
                           @Value("${app.pptmaster.read-timeout-ms:180000}") int readTimeoutMs,
                           @Value("${app.pptmaster.poll-interval-ms:2000}") long pollIntervalMs,
                           @Value("${app.pptmaster.poll-max-ms:240000}") long pollMaxMs,
                           @Value("${app.providers.courseware-renderer:stub}") String rendererProvider,
                           ObjectMapper objectMapper) {
        this.baseUrl = baseUrl == null ? "" : baseUrl.replaceAll("/+$", "");
        this.enabled = "pptmaster".equalsIgnoreCase(rendererProvider);
        this.pollIntervalMs = Math.max(pollIntervalMs, 10);
        this.pollMaxMs = Math.max(pollMaxMs, this.pollIntervalMs);
        this.objectMapper = objectMapper;
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofMillis(connectTimeoutMs));
        factory.setReadTimeout(Duration.ofMillis(readTimeoutMs));
        RestClient.Builder builder = RestClient.builder()
                .requestFactory(factory)
                .baseUrl(this.baseUrl)
                .defaultHeader(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
                .defaultHeader(HttpHeaders.ACCEPT, MediaType.APPLICATION_JSON_VALUE);
        if (token != null && !token.isBlank()) {
            builder.defaultHeader(HttpHeaders.AUTHORIZATION, "Bearer " + token);
        }
        this.restClient = builder.build();
    }

    /** True when the configured courseware renderer is pptmaster, i.e. the service is expected to exist. */
    public boolean enabled() {
        return enabled;
    }

    public String baseUrl() {
        return baseUrl;
    }

    /** Calls /v1/health; returns the service version, or throws AppException with the reason. */
    public String healthVersion() {
        try {
            return call(() -> restClient.get().uri("/v1/health").retrieve().body(JsonNode.class)).path("version").asText("");
        } catch (ResourceAccessException ex) {
            throw unreachable(ex);
        }
    }

    public CheckResult check(JsonNode slide) {
        ObjectNode body = objectMapper.createObjectNode();
        body.put("template", TEMPLATE);
        body.set("slide", slide);
        RuntimeException last = null;
        for (int attempt = 1; attempt <= CHECK_ATTEMPTS; attempt++) {
            try {
                JsonNode response = call(() -> restClient.post().uri("/v1/check").body(body).retrieve().body(JsonNode.class));
                List<Issue> issues = new ArrayList<>();
                response.path("issues").forEach(item -> issues.add(new Issue(
                        item.path("severity").asText("error"),
                        item.path("slot").asText(""),
                        item.path("message").asText(""))));
                return new CheckResult(response.path("passed").asBoolean(false), issues, response.path("svg").asText(""));
            } catch (ResourceAccessException | ServiceUnreachableException ex) {
                // a dropped connection or a cut-off reply; checking the same slide again is safe
                last = ex;
                log.warn("pptmaster check attempt {} failed: {}", attempt, ex.getMessage());
            }
        }
        throw last instanceof ServiceUnreachableException unreachableReply ? unreachableReply : unreachable(last);
    }

    public RenderResult render(String title, String footer, JsonNode slides) {
        ObjectNode body = objectMapper.createObjectNode();
        body.put("template", TEMPLATE);
        body.put("title", title == null ? "" : title);
        if (footer != null && !footer.isBlank()) {
            body.put("footer", footer);
        }
        body.set("slides", slides);
        String jobId;
        try {
            jobId = call(() -> restClient.post().uri("/v1/render").body(body).retrieve().body(JsonNode.class))
                    .path("jobId").asText("");
        } catch (ResourceAccessException ex) {
            throw unreachable(ex);
        }
        if (jobId.isBlank()) {
            throw new AppException(ErrorCode.SERVICE_UNAVAILABLE, "PPT 转换服务未返回任务编号");
        }
        long deadline = System.currentTimeMillis() + pollMaxMs;
        while (true) {
            JsonNode status;
            try {
                status = call(() -> restClient.get().uri("/v1/render/{id}", jobId).retrieve().body(JsonNode.class));
            } catch (ResourceAccessException | ServiceUnreachableException ex) {
                // a missed poll is not a failed render; keep polling until the deadline
                if (System.currentTimeMillis() > deadline) {
                    throw ex instanceof ServiceUnreachableException reply ? reply : unreachable(ex);
                }
                log.warn("pptmaster status poll failed, retrying: {}", ex.getMessage());
                sleep();
                continue;
            }
            String state = status.path("status").asText("");
            if ("done".equals(state)) {
                break;
            }
            if ("failed".equals(state)) {
                throw new AppException(ErrorCode.SERVICE_UNAVAILABLE,
                        "PPT 转换失败: " + truncate(status.path("error").asText("unknown error"), 900));
            }
            if (System.currentTimeMillis() > deadline) {
                throw new ServiceUnreachableException("PPT 转换超时（" + pollMaxMs / 1000 + " 秒）");
            }
            sleep();
        }
        JsonNode result = null;
        for (int attempt = 1; result == null; attempt++) {
            try {
                result = call(() -> restClient.get().uri("/v1/render/{id}/result", jobId).retrieve().body(JsonNode.class));
            } catch (ResourceAccessException | ServiceUnreachableException ex) {
                if (attempt >= CHECK_ATTEMPTS) {
                    throw ex instanceof ServiceUnreachableException reply ? reply : unreachable(ex);
                }
                log.warn("pptmaster result attempt {} failed: {}", attempt, ex.getMessage());
                sleep();
            }
        }
        byte[] pptx = Base64.getDecoder().decode(result.path("pptx").asText(""));
        List<Page> pages = new ArrayList<>();
        result.path("pages").forEach(page -> pages.add(new Page(page.path("index").asInt(), page.path("svg").asText(""))));
        List<String> warnings = new ArrayList<>();
        result.path("warnings").forEach(w -> warnings.add(w.asText()));
        if (pptx.length == 0 || pages.isEmpty()) {
            throw new AppException(ErrorCode.SERVICE_UNAVAILABLE, "PPT 转换服务返回了空结果");
        }
        return new RenderResult(pptx, pages, warnings);
    }

    private JsonNode call(java.util.function.Supplier<JsonNode> request) {
        try {
            JsonNode node = request.get();
            if (node == null) {
                throw new AppException(ErrorCode.SERVICE_UNAVAILABLE, "PPT 转换服务返回了空响应");
            }
            return node;
        } catch (HttpClientErrorException ex) {
            int status = ex.getStatusCode().value();
            String message = switch (status) {
                case 401 -> "PPT 转换服务鉴权失败（401），请检查 app.pptmaster.token";
                case 429 -> "PPT 转换服务繁忙（429），请稍后重试";
                default -> "PPT 转换服务拒绝请求（" + status + "）: " + truncate(ex.getResponseBodyAsString(), 300);
            };
            if (status == 429) {
                throw new ServiceUnreachableException(message);
            }
            throw new AppException(ErrorCode.SERVICE_UNAVAILABLE, message);
        } catch (HttpServerErrorException ex) {
            throw new ServiceUnreachableException("PPT 转换服务内部错误（" + ex.getStatusCode().value() + "）");
        } catch (ResourceAccessException ex) {
            throw ex;
        } catch (RestClientException ex) {
            // usually a proxy or gateway page in place of the service's JSON
            throw new ServiceUnreachableException("PPT 转换服务响应无效: " + truncate(ex.getMessage(), 300));
        }
    }

    private AppException unreachable(Exception cause) {
        log.warn("pptmaster unreachable baseUrl={} reason={}", baseUrl, cause == null ? "" : cause.getMessage());
        return new ServiceUnreachableException(UNREACHABLE_MESSAGE + "（" + baseUrl + "）");
    }

    private void sleep() {
        try {
            Thread.sleep(pollIntervalMs);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new AppException(ErrorCode.SERVICE_UNAVAILABLE, "PPT 转换等待被中断");
        }
    }

    private static String truncate(String value, int max) {
        if (value == null) {
            return "";
        }
        return value.length() <= max ? value : value.substring(0, max) + "…";
    }

    public record Issue(String severity, String slot, String message) {
        public boolean isError() {
            return "error".equalsIgnoreCase(severity);
        }
    }

    public record CheckResult(boolean passed, List<Issue> issues, String svg) {
    }

    public record Page(int index, String svg) {
    }

    public record RenderResult(byte[] pptx, List<Page> pages, List<String> warnings) {
    }
}
