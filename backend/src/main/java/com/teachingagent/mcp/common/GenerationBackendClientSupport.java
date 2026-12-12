package com.teachingagent.mcp.common;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JavaType;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.ClientHttpResponse;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.StreamUtils;
import org.springframework.util.StringUtils;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.io.IOException;
import java.net.ConnectException;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;

@Component
@Profile("mcp")
public class GenerationBackendClientSupport {

    private static final Logger log = LoggerFactory.getLogger(GenerationBackendClientSupport.class);

    private final RestClient restClient;
    private final ObjectMapper objectMapper;
    private final McpBackendProperties properties;

    public GenerationBackendClientSupport(RestClient restClient,
                                          ObjectMapper objectMapper,
                                          McpBackendProperties properties) {
        this.restClient = restClient;
        this.objectMapper = objectMapper;
        this.properties = properties;
    }

    public GenerationBackendModels.GenerationJobResponse createGenerationJob(String operation,
                                                                             String projectId,
                                                                             String title,
                                                                             String outputType,
                                                                             Map<String, String> contentProfileValues) {
        requireText(projectId, "projectId 不能为空");
        requireText(title, "title 不能为空");

        ObjectNode request = objectMapper.createObjectNode();
        request.put("title", title.trim());
        request.put("outputType", outputType);
        request.set("contentProfile", buildContentProfile(contentProfileValues));
        request.set("sourceSelection", buildUploadSourceSelection());

        return postJson(
                "/projects/%s/generation-jobs".formatted(projectId.trim()),
                request,
                javaType(GenerationBackendModels.GenerationJobResponse.class),
                operation
        );
    }

    public GenerationBackendModels.GenerationSourceResponse uploadTextSource(String operation,
                                                                             String generationJobId,
                                                                             String inputFieldName,
                                                                             String content,
                                                                             String sourceType,
                                                                             String fileName,
                                                                             MediaType contentType) {
        requireText(generationJobId, "generationJobId 不能为空");
        if (!StringUtils.hasText(content) || content.trim().isEmpty()) {
            throw new McpToolException(inputFieldName + " 不能为空");
        }

        byte[] body = content.getBytes(StandardCharsets.UTF_8);
        if (body.length > properties.getMaxSourceBytes()) {
            throw new McpToolException(inputFieldName + " 超出限制，当前大小为 %d bytes，最大允许 %d bytes"
                    .formatted(body.length, properties.getMaxSourceBytes()));
        }

        LinkedMultiValueMap<String, Object> form = new LinkedMultiValueMap<>();
        form.add("file", buildFilePart(body, fileName, contentType));
        form.add("sourceType", sourceType);
        form.add("fileName", fileName);
        form.add("autoStartRender", "true");

        return postMultipart(
                "/generation-jobs/%s/sources".formatted(generationJobId.trim()),
                form,
                javaType(GenerationBackendModels.GenerationSourceResponse.class),
                operation
        );
    }

    public GenerationBackendModels.GenerationJobResponse getGenerationJob(String operation, String generationJobId) {
        requireText(generationJobId, "generationJobId 不能为空");
        return getJson(
                "/generation-jobs/%s".formatted(generationJobId.trim()),
                javaType(GenerationBackendModels.GenerationJobResponse.class),
                operation
        );
    }

    public GenerationBackendModels.PageResultResponse<GenerationBackendModels.ArtifactResponse> getArtifacts(String operation,
                                                                                                              String generationJobId) {
        requireText(generationJobId, "generationJobId 不能为空");
        JavaType pageType = objectMapper.getTypeFactory()
                .constructParametricType(GenerationBackendModels.PageResultResponse.class, GenerationBackendModels.ArtifactResponse.class);
        return getJson(
                "/generation-jobs/%s/artifacts?page=1&pageSize=%d".formatted(generationJobId.trim(), properties.getArtifactPageSize()),
                pageType,
                operation
        );
    }

    public GenerationBackendModels.AccessLinkResponse getDownloadUrl(String operation, String artifactId) {
        requireText(artifactId, "artifactId 不能为空");
        return getJson(
                "/artifacts/%s/access-link".formatted(artifactId.trim()),
                javaType(GenerationBackendModels.AccessLinkResponse.class),
                operation
        );
    }

    private ObjectNode buildContentProfile(Map<String, String> values) {
        ObjectNode contentProfile = objectMapper.createObjectNode();
        for (Map.Entry<String, String> entry : values.entrySet()) {
            if (StringUtils.hasText(entry.getValue())) {
                contentProfile.put(entry.getKey(), entry.getValue().trim());
            }
        }
        return contentProfile;
    }

    private ObjectNode buildUploadSourceSelection() {
        ObjectNode node = objectMapper.createObjectNode();
        node.put("mode", "UPLOAD");
        return node;
    }

    private HttpEntity<ByteArrayResource> buildFilePart(byte[] content, String fileName, MediaType mediaType) {
        ByteArrayResource resource = new ByteArrayResource(content) {
            @Override
            public String getFilename() {
                return fileName;
            }
        };
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(mediaType);
        headers.setContentDispositionFormData("file", fileName);
        return new HttpEntity<>(resource, headers);
    }

    private <T> T getJson(String path, JavaType bodyType, String operation) {
        return execute(operation, bodyType, () -> restClient.get()
                .uri(joinPath(path))
                .headers(headers -> applyCommonHeaders(headers, operation))
                .exchange((request, response) -> readResponse(response)));
    }

    private <T> T postJson(String path, Object requestBody, JavaType bodyType, String operation) {
        return execute(operation, bodyType, () -> restClient.post()
                .uri(joinPath(path))
                .headers(headers -> {
                    applyCommonHeaders(headers, operation);
                    headers.setContentType(MediaType.APPLICATION_JSON);
                })
                .body(requestBody)
                .exchange((request, response) -> readResponse(response)));
    }

    private <T> T postMultipart(String path, LinkedMultiValueMap<String, Object> form, JavaType bodyType, String operation) {
        return execute(operation, bodyType, () -> restClient.post()
                .uri(joinPath(path))
                .headers(headers -> {
                    applyCommonHeaders(headers, operation);
                    headers.setContentType(MediaType.MULTIPART_FORM_DATA);
                })
                .body(form)
                .exchange((request, response) -> readResponse(response)));
    }

    private <T> T execute(String operation, JavaType bodyType, Supplier<String> invocation) {
        try {
            String responseBody = invocation.get();
            if (!StringUtils.hasText(responseBody)) {
                throw new McpToolException(operation + " 后端返回空响应");
            }
            GenerationBackendModels.ApiResponseEnvelope<T> envelope = objectMapper.readValue(
                    responseBody,
                    objectMapper.getTypeFactory().constructParametricType(GenerationBackendModels.ApiResponseEnvelope.class, bodyType)
            );
            if (envelope == null) {
                throw new McpToolException(operation + " 后端返回空 JSON 对象");
            }
            if (envelope.code() != 0) {
                throw new McpToolException(operation + " 后端返回失败 code=" + envelope.code()
                        + ", message=" + safeText(envelope.message()));
            }
            if (envelope.data() == null) {
                throw new McpToolException(operation + " 后端响应缺少 data 字段");
            }
            return envelope.data();
        } catch (BackendHttpException ex) {
            throw new McpToolException(operation + " 请求失败: " + summarizeBackendError(ex), ex);
        } catch (JsonProcessingException ex) {
            throw new McpToolException(operation + " 后端响应反序列化失败: " + safeText(ex.getOriginalMessage()), ex);
        } catch (ResourceAccessException ex) {
            throw new McpToolException(operation + " 请求超时或后端不可达: " + summarizeTransportError(ex), ex);
        } catch (RestClientException ex) {
            throw new McpToolException(operation + " 请求失败: " + safeText(ex.getMessage()), ex);
        }
    }

    private void applyCommonHeaders(HttpHeaders headers, String operation) {
        headers.setAccept(List.of(MediaType.APPLICATION_JSON));
        headers.set("X-Trace-Id", UUID.randomUUID().toString().replace("-", ""));
        if (properties.getAuth().isBearerEnabled()) {
            headers.setBearerAuth(properties.getAuth().getBearerToken());
        }
        log.debug("Calling backend for operation={} pathBase={}", operation, properties.getBackendBaseUrl());
    }

    private String readResponse(ClientHttpResponse response) throws IOException {
        String responseBody = StreamUtils.copyToString(response.getBody(), StandardCharsets.UTF_8);
        if (response.getStatusCode().isError()) {
            throw new BackendHttpException(response.getStatusCode().value(), responseBody);
        }
        return responseBody;
    }

    private String summarizeBackendError(BackendHttpException ex) {
        GenerationBackendModels.BackendErrorResponse error = tryRead(ex.responseBody(), GenerationBackendModels.BackendErrorResponse.class);
        if (error != null) {
            StringBuilder message = new StringBuilder();
            message.append("HTTP ").append(ex.status()).append(' ');
            message.append(safeText(error.message()));
            if (error.code() != 0) {
                message.append(" (code=").append(error.code()).append(')');
            }
            if (StringUtils.hasText(error.suggestion())) {
                message.append("; suggestion=").append(error.suggestion());
            }
            if (StringUtils.hasText(error.traceId())) {
                message.append("; traceId=").append(error.traceId());
            }
            return message.toString();
        }

        if (ex.status() == 401 && !properties.getAuth().isBearerEnabled()) {
            return "HTTP 401 未认证；后端要求 Bearer Token，请启用 app.mcp.ppt.auth.bearer-enabled 并配置 bearer-token";
        }

        if (!StringUtils.hasText(ex.responseBody())) {
            return "HTTP " + ex.status() + "，后端未返回错误详情";
        }
        return "HTTP " + ex.status() + ' ' + truncate(ex.responseBody());
    }

    private String summarizeTransportError(ResourceAccessException ex) {
        Throwable root = rootCause(ex);
        String detail = safeText(root.getMessage());
        String lowerDetail = detail.toLowerCase(Locale.ROOT);
        if (lowerDetail.contains("server authentication")) {
            if (!properties.getAuth().isBearerEnabled()) {
                return "HTTP 401 未认证；后端要求 Bearer Token，请启用 app.mcp.ppt.auth.bearer-enabled 并配置 bearer-token";
            }
            return "HTTP 401 未认证；当前 Bearer Token 可能无效或已过期";
        }
        if (isTimeout(root)) {
            return "请求超时，readTimeout=" + properties.getReadTimeout();
        }
        if (root instanceof ConnectException) {
            return "后端不可达: " + safeText(root.getMessage());
        }
        return detail;
    }

    private boolean isTimeout(Throwable throwable) {
        String message = safeText(throwable == null ? null : throwable.getMessage()).toLowerCase(Locale.ROOT);
        return throwable instanceof SocketTimeoutException || message.contains("timed out");
    }

    private Throwable rootCause(Throwable throwable) {
        Throwable current = throwable;
        while (current != null && current.getCause() != null && current.getCause() != current) {
            current = current.getCause();
        }
        return current == null ? throwable : current;
    }

    private <T> T tryRead(String body, Class<T> responseType) {
        if (!StringUtils.hasText(body)) {
            return null;
        }
        try {
            return objectMapper.readValue(body, responseType);
        } catch (Exception ex) {
            return null;
        }
    }

    private JavaType javaType(Class<?> type) {
        return objectMapper.getTypeFactory().constructType(type);
    }

    private String joinPath(String path) {
        String baseUrl = properties.getBackendBaseUrl().trim();
        if (baseUrl.endsWith("/")) {
            baseUrl = baseUrl.substring(0, baseUrl.length() - 1);
        }
        if (path.startsWith("/")) {
            return baseUrl + path;
        }
        return baseUrl + "/" + path;
    }

    private void requireText(String value, String message) {
        if (!StringUtils.hasText(value)) {
            throw new McpToolException(message);
        }
    }

    private String safeText(String text) {
        if (!StringUtils.hasText(text)) {
            return "unknown";
        }
        return text.replaceAll("\\s+", " ").trim();
    }

    private String truncate(String value) {
        String text = safeText(value);
        if (text.length() <= 300) {
            return text;
        }
        return text.substring(0, 300) + "...";
    }

    private static final class BackendHttpException extends RuntimeException {

        private final int status;
        private final String responseBody;

        private BackendHttpException(int status, String responseBody) {
            super("HTTP " + status);
            this.status = status;
            this.responseBody = responseBody;
        }

        public int status() {
            return status;
        }

        public String responseBody() {
            return responseBody;
        }
    }
}
