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
import com.teachingagent.common.error.ErrorCode;
import com.teachingagent.common.exception.AppException;
import com.teachingagent.common.trace.TraceIdContext;
import com.teachingagent.generation.pipeline.prompt.PromptTemplateLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.StreamUtils;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.io.IOException;
import java.net.ConnectException;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@Component
@ConditionalOnProperty(prefix = "app.providers", name = "ai", havingValue = "openai-compatible")
public class OpenAiCompatibleAiGenerationProvider implements AiGenerationProvider {

    private static final Logger log = LoggerFactory.getLogger(OpenAiCompatibleAiGenerationProvider.class);
    private static final String MISCONFIGURED = "AI_OPENAI_COMPAT_MISCONFIGURED";
    private static final String UNREACHABLE = "AI_OPENAI_COMPAT_UNREACHABLE";
    private static final String TIMEOUT = "AI_OPENAI_COMPAT_TIMEOUT";
    private static final String EMPTY_RESPONSE = "AI_OPENAI_COMPAT_EMPTY_RESPONSE";
    private static final String INVALID_RESPONSE = "AI_OPENAI_COMPAT_INVALID_RESPONSE";
    private static final String UPSTREAM_ERROR = "AI_OPENAI_COMPAT_UPSTREAM_ERROR";
    private static final double DEFAULT_TEMPERATURE = 0.0d;
    /** Output budget for the one retry of a reply that ran out of tokens while still reasoning. */
    static final int LENGTH_RETRY_MAX_TOKENS = 32768;
    private static final java.util.regex.Pattern LENGTH_FINISH =
            java.util.regex.Pattern.compile("\"finish_reason\"\\s*:\\s*\"length\"");

    private static final String FALLBACK_JSON_ONLY_INSTRUCTION = """
            你是教学内容生成后端的 AI provider。
            你必须只返回一个 JSON 对象，不要输出 markdown 代码块、解释、前后缀或多余文本。
            success=true 时 errorCode 和 errorMessage 必须为 null。
            success=false 时必须给出 errorCode 和 errorMessage，并保持返回结构合法。
            """;

    private static final String FALLBACK_JSON_REPAIR_INSTRUCTION = """
            你是一个 JSON 修复器。
            你会收到一段原始模型输出，它本来应该是单个 JSON 对象，但可能混入了 markdown 代码块、未转义的引号、换行或反斜杠。
            你必须只输出修复后的单个 JSON 对象，不要解释，不要省略业务字段，不要改字段名。
            """;

    private static final String FALLBACK_JSON_REPAIR_PROMPT = """
            任务：把下面这段输出修复成严格合法的 JSON 对象。
            规则：
            - 只输出一个 JSON 对象。
            - 保留原始字段、层级和业务文本。
            - 修复字符串中的双引号、换行、反斜杠和代码块包裹问题。
            - 如果字段值包含 HTML、Markdown 或 URL，必须保留为合法 JSON string。
            - 不要新增解释、注释或额外字段。
            原始输出：
            {{rawOutput}}
            """;

    private final PromptTemplateLoader promptTemplateLoader;

    private final RestClient restClient;
    private final ObjectMapper objectMapper;
    private final String baseUrl;
    private final String apiKey;
    private final String model;
    /** Model for teacher-requested slide edits (the QLoRA-adapted operations branch); defaults to {@link #model}. */
    private final String operationsModel;
    private final int timeoutMs;
    private final int connectTimeoutMs;
    private final int readTimeoutMs;
    private final double temperature;
    private final int maxTokens;

    /** One model for every task (used for the preference judge and in tests). */
    public OpenAiCompatibleAiGenerationProvider(String baseUrl, String apiKey, String model, int timeoutMs,
                                                int connectTimeoutMs, int readTimeoutMs, double temperature,
                                                int maxTokens, ObjectMapper objectMapper,
                                                PromptTemplateLoader promptTemplateLoader) {
        this(baseUrl, apiKey, model, null, timeoutMs, connectTimeoutMs, readTimeoutMs, temperature, maxTokens,
                objectMapper, promptTemplateLoader);
    }

    @Autowired
    public OpenAiCompatibleAiGenerationProvider(@Value("${app.ai.base-url:}") String baseUrl,
                                                @Value("${app.ai.api-key:}") String apiKey,
                                                @Value("${app.ai.model:MiniMax-M2.5}") String model,
                                                @Value("${app.ai.operations-model:}") String operationsModel,
                                                @Value("${app.ai.timeout-ms:90000}") int timeoutMs,
                                                @Value("${app.ai.connect-timeout-ms:10000}") int connectTimeoutMs,
                                                @Value("${app.ai.read-timeout-ms:90000}") int readTimeoutMs,
                                                @Value("${app.ai.temperature:0.0}") double temperature,
                                                @Value("${app.ai.max-tokens:8192}") int maxTokens,
                                                ObjectMapper objectMapper,
                                                PromptTemplateLoader promptTemplateLoader) {
        this.baseUrl = normalizeBaseUrl(baseUrl);
        this.apiKey = apiKey;
        this.model = model == null ? null : model.trim();
        this.operationsModel = hasText(operationsModel) ? operationsModel.trim() : this.model;
        this.timeoutMs = positive(timeoutMs, 90000);
        this.connectTimeoutMs = boundedTimeout(connectTimeoutMs, this.timeoutMs, 10000);
        this.readTimeoutMs = boundedTimeout(readTimeoutMs, this.timeoutMs, this.timeoutMs);
        this.temperature = normalizeTemperature(temperature);
        this.maxTokens = positive(maxTokens, 8192);
        this.objectMapper = objectMapper;
        this.promptTemplateLoader = promptTemplateLoader;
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
        return chatCompletion(
                "understand",
                request,
                renderPrompt("understand-prompt", writeJson(request)),
                AiUnderstandingResult.class,
                (code, message, warnings) -> new AiUnderstandingResult(false, null, null, warnings, code, message)
        );
    }

    @Override
    public AiSlideOutlineResponse generateSlideOutline(AiCoursewareGenerateRequest request) {
        return chatCompletion(
                "slide-outline",
                request,
                renderPrompt("slide-outline-prompt", writeJson(request)),
                AiSlideOutlineResponse.class,
                (code, message, warnings) -> new AiSlideOutlineResponse(false, null, null, warnings, code, message)
        );
    }

    @Override
    public AiSemesterPlanResponse generateSemesterPlan(AiSemesterPlanRequest request) {
        String stage = request.confirmedGoals() == null ? "semester-goals" : "semester-outlines";
        return chatCompletion(
                stage,
                request,
                renderPrompt(stage + "-prompt", writeJson(request)),
                AiSemesterPlanResponse.class,
                (code, message, warnings) -> new AiSemesterPlanResponse(false, null, warnings, code, message)
        );
    }

    @Override
    public AiSlideContentResponse generateSlideContent(AiSlideContentRequest request) {
        return generateSlideContent(request, null);
    }

    /**
     * Writes a slide. A teacher-requested edit (the request carries the teacher's instruction) goes to
     * the operations model, a new slide to the generation model. {@code temperature} overrides the
     * configured one when set, so edit candidates can differ from each other.
     */
    @Override
    public AiSlideContentResponse generateSlideContent(AiSlideContentRequest request, Double temperature) {
        boolean edit = request.teacherInstruction() != null && !request.teacherInstruction().isBlank();
        return chatCompletion(
                edit ? "slide-edit" : "slide-content",
                edit ? operationsModel : model,
                temperature == null ? this.temperature : normalizeTemperature(temperature),
                request,
                renderSlideContentPrompt(writeJson(request)),
                AiSlideContentResponse.class,
                (code, message, warnings) -> new AiSlideContentResponse(false, null, warnings, code, message)
        );
    }

    @Override
    public AiGameGenerateResponse generateGame(AiGameGenerateRequest request) {
        return chatCompletion(
                "game",
                request,
                renderPrompt("game-prompt", writeJson(request)),
                AiGameGenerateResponse.class,
                (code, message, warnings) -> new AiGameGenerateResponse(false, null, null, warnings, code, message)
        );
    }

    @Override
    public AiAnimationGenerateResponse generateAnimation(AiAnimationGenerateRequest request) {
        return chatCompletion(
                "animation",
                request,
                renderPrompt("animation-prompt", writeJson(request)),
                AiAnimationGenerateResponse.class,
                (code, message, warnings) -> new AiAnimationGenerateResponse(false, null, null, warnings, code, message)
        );
    }

    @Override
    public String provider() {
        return "openai-compatible";
    }

    @Override
    public AiProviderHealth health() {
        if (!configured()) {
            return new AiProviderHealth(
                    "MISSING_CONFIGURATION",
                    false,
                    false,
                    joinPath("/models"),
                    null,
                    "OpenAI compatible AI provider requires app.ai.base-url, app.ai.api-key and app.ai.model"
            );
        }
        String endpoint = joinPath("/models");
        String traceId = TraceIdContext.get();
        long startedAt = System.nanoTime();
        try {
            String body = restClient.get()
                    .uri(endpoint)
                    .headers(headers -> applyCommonHeaders(headers, traceId))
                    .retrieve()
                    .onStatus(status -> status.isError(), (req, res) -> {
                        String responseBody = readBody(res);
                        throw new OpenAiCompatibleHttpException(
                                res.getStatusCode().value(),
                                summarizeRemoteError(responseBody)
                        );
                    })
                    .body(String.class);
            long elapsedMs = elapsedMs(startedAt);
            if (body == null || body.isBlank()) {
                log.warn("AI openai-compatible health invalid endpoint={} status={} elapsedMs={} traceId={} reason=empty-body",
                        endpoint, 200, elapsedMs, traceId);
                return new AiProviderHealth("INVALID_RESPONSE", true, false, endpoint, 200, "models endpoint returned empty body");
            }
            try {
                objectMapper.readTree(body);
            } catch (JsonProcessingException ex) {
                log.warn("AI openai-compatible health invalid endpoint={} status={} elapsedMs={} traceId={} reason={}",
                        endpoint, 200, elapsedMs, traceId, ex.getOriginalMessage());
                return new AiProviderHealth("INVALID_RESPONSE", true, false, endpoint, 200, "models endpoint returned non-json body");
            }
            log.info("AI openai-compatible health ready endpoint={} status={} elapsedMs={} traceId={}",
                    endpoint, 200, elapsedMs, traceId);
            return new AiProviderHealth("READY", true, true, endpoint, 200, "OpenAI compatible models endpoint responded with JSON");
        } catch (OpenAiCompatibleHttpException ex) {
            long elapsedMs = elapsedMs(startedAt);
            if (ex.httpStatus == 404 || ex.httpStatus == 405) {
                log.info("AI openai-compatible health configured endpoint={} status={} elapsedMs={} traceId={} reason={}",
                        endpoint, ex.httpStatus, elapsedMs, traceId, ex.getMessage());
                return new AiProviderHealth("CONFIGURED", true, false, endpoint, ex.httpStatus,
                        "OpenAI compatible endpoint reachable but /models is not implemented");
            }
            log.warn("AI openai-compatible health failed endpoint={} status={} elapsedMs={} traceId={} reason={}",
                    endpoint, ex.httpStatus, elapsedMs, traceId, ex.getMessage());
            return new AiProviderHealth("UNREACHABLE", true, false, endpoint, ex.httpStatus,
                    "models endpoint returned " + ex.httpStatus + ": " + ex.getMessage());
        } catch (ResourceAccessException ex) {
            long elapsedMs = elapsedMs(startedAt);
            String detail = summarizeTransportError(ex);
            String status = isTimeout(ex) ? "TIMEOUT" : "UNREACHABLE";
            log.warn("AI openai-compatible health failed endpoint={} elapsedMs={} traceId={} status={} reason={}",
                    endpoint, elapsedMs, traceId, status, detail);
            return new AiProviderHealth(status, true, false, endpoint, null, detail);
        } catch (RestClientException ex) {
            long elapsedMs = elapsedMs(startedAt);
            String status = isTimeout(ex) ? "TIMEOUT" : "INVALID_RESPONSE";
            String detail = isTimeout(ex)
                    ? "AI OpenAI compatible request timed out after %d ms".formatted(readTimeoutMs)
                    : safeMessage(ex);
            log.warn("AI openai-compatible health invalid endpoint={} elapsedMs={} traceId={} status={} reason={}",
                    endpoint, elapsedMs, traceId, status, detail);
            return new AiProviderHealth(status, true, false, endpoint, null, detail);
        }
    }

    public boolean configured() {
        return hasText(baseUrl) && hasText(apiKey) && hasText(model);
    }

    private <Req, Resp> Resp chatCompletion(String operation,
                                           Req request,
                                           String taskPrompt,
                                           Class<Resp> responseType,
                                           FailureFactory<Resp> failureFactory) {
        return chatCompletion(operation, model, temperature, request, taskPrompt, responseType, failureFactory);
    }

    private <Req, Resp> Resp chatCompletion(String operation,
                                           String model,
                                           double temperature,
                                           Req request,
                                           String taskPrompt,
                                           Class<Resp> responseType,
                                           FailureFactory<Resp> failureFactory) {
        if (!configured()) {
            return failureFactory.create(
                    MISCONFIGURED,
                    "OpenAI compatible AI provider requires app.ai.base-url, app.ai.api-key and app.ai.model",
                    List.of("provider=openai-compatible", "configuration=incomplete")
            );
        }
        String endpoint = joinPath("/chat/completions");
        String traceId = TraceIdContext.get();
        long startedAt = System.nanoTime();
        try {
            String body = post(endpoint, traceId, buildChatRequest(taskPrompt, model, temperature, maxTokens));
            if (hasText(body) && !hasText(extractMessageContent(body)) && cutOffForLength(body)
                    && maxTokens < LENGTH_RETRY_MAX_TOKENS) {
                // The model spent the whole budget reasoning and never wrote the answer: once more with room for both.
                log.warn("AI openai-compatible request ran out of tokens before answering operation={} maxTokens={}; retrying with {}",
                        operation, maxTokens, LENGTH_RETRY_MAX_TOKENS);
                body = post(endpoint, traceId, buildChatRequest(taskPrompt, model, temperature, LENGTH_RETRY_MAX_TOKENS));
            }
            long elapsedMs = elapsedMs(startedAt);
            if (body == null || body.isBlank()) {
                log.warn("AI openai-compatible request empty endpoint={} operation={} elapsedMs={} traceId={}",
                        endpoint, operation, elapsedMs, traceId);
                return failureFactory.create(
                        EMPTY_RESPONSE,
                        "AI OpenAI compatible provider returned empty response body",
                        requestWarnings(endpoint, elapsedMs)
                );
            }
            String content = extractMessageContent(body);
            if (!hasText(content)) {
                log.warn("AI openai-compatible request invalid endpoint={} operation={} elapsedMs={} traceId={} reason=no-message-content",
                        endpoint, operation, elapsedMs, traceId);
                return failureFactory.create(
                        INVALID_RESPONSE,
                        "AI OpenAI compatible provider returned empty message content",
                        requestWarnings(endpoint, elapsedMs)
                );
            }
            Resp response;
            try {
                response = readResponse(operation, endpoint, traceId, content, responseType);
            } catch (JsonProcessingException ex) {
                log.warn("AI openai-compatible request invalid endpoint={} operation={} elapsedMs={} traceId={} reason={}",
                        endpoint, operation, elapsedMs, traceId, ex.getOriginalMessage());
                return failureFactory.create(
                        INVALID_RESPONSE,
                        "AI OpenAI compatible provider returned invalid JSON response",
                        requestWarnings(endpoint, elapsedMs)
                );
            }
            log.info("AI openai-compatible request succeeded endpoint={} operation={} status={} elapsedMs={} traceId={} model={}",
                    endpoint, operation, 200, elapsedMs, traceId, model);
            return response;
        } catch (OpenAiCompatibleHttpException ex) {
            long elapsedMs = elapsedMs(startedAt);
            log.warn("AI openai-compatible request failed endpoint={} operation={} status={} elapsedMs={} traceId={} reason={}",
                    endpoint, operation, ex.httpStatus, elapsedMs, traceId, ex.getMessage());
            return failureFactory.create(
                    UPSTREAM_ERROR,
                    "AI OpenAI compatible provider returned HTTP " + ex.httpStatus + ": " + ex.getMessage(),
                    requestWarnings(endpoint, elapsedMs)
            );
        } catch (ResourceAccessException ex) {
            long elapsedMs = elapsedMs(startedAt);
            String errorCode = isTimeout(ex) ? TIMEOUT : UNREACHABLE;
            String detail = summarizeTransportError(ex);
            log.warn("AI openai-compatible transport failure endpoint={} operation={} elapsedMs={} traceId={} errorCode={} reason={}",
                    endpoint, operation, elapsedMs, traceId, errorCode, detail);
            return failureFactory.create(errorCode, detail, requestWarnings(endpoint, elapsedMs));
        } catch (RestClientException ex) {
            long elapsedMs = elapsedMs(startedAt);
            String errorCode = isTimeout(ex) ? TIMEOUT : INVALID_RESPONSE;
            String detail = isTimeout(ex)
                    ? "AI OpenAI compatible request timed out after %d ms".formatted(readTimeoutMs)
                    : "AI OpenAI compatible provider returned invalid response: " + safeMessage(ex);
            log.warn("AI openai-compatible request invalid endpoint={} operation={} elapsedMs={} traceId={} errorCode={} reason={}",
                    endpoint, operation, elapsedMs, traceId, errorCode, detail);
            return failureFactory.create(errorCode, detail, requestWarnings(endpoint, elapsedMs));
        }
    }

    public String rawChatCompletion(String operation, String systemPrompt, String userPrompt) {
        if (!configured()) {
            throw new AppException(ErrorCode.SERVICE_UNAVAILABLE,
                    "OpenAI compatible AI provider requires app.ai.base-url, app.ai.api-key and app.ai.model");
        }
        String endpoint = joinPath("/chat/completions");
        String traceId = TraceIdContext.get();
        long startedAt = System.nanoTime();
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("model", model);
        payload.put("messages", List.of(
                Map.of("role", "system", "content", systemPrompt),
                Map.of("role", "user", "content", userPrompt)
        ));
        payload.put("temperature", temperature);
        payload.put("max_tokens", maxTokens);
        payload.put("stream", true);
        try {
            String body = restClient.post()
                    .uri(endpoint)
                    .headers(headers -> applyCommonHeaders(headers, traceId))
                    .body(payload)
                    .retrieve()
                    .onStatus(status -> status.isError(), (req, res) -> {
                        String responseBody = readBody(res);
                        throw new OpenAiCompatibleHttpException(
                                res.getStatusCode().value(),
                                summarizeRemoteError(responseBody)
                        );
                    })
                    .body(String.class);
            long elapsedMs = elapsedMs(startedAt);
            if (body == null || body.isBlank()) {
                log.warn("AI openai-compatible request empty endpoint={} operation={} elapsedMs={} traceId={}",
                        endpoint, operation, elapsedMs, traceId);
                throw new AppException(ErrorCode.SERVICE_UNAVAILABLE, "AI provider returned empty response body");
            }
            String content = extractMessageContent(body);
            if (!hasText(content)) {
                log.warn("AI openai-compatible request invalid endpoint={} operation={} elapsedMs={} traceId={} reason=no-message-content",
                        endpoint, operation, elapsedMs, traceId);
                throw new AppException(ErrorCode.SERVICE_UNAVAILABLE, "AI provider returned empty message content");
            }
            log.info("AI openai-compatible request succeeded endpoint={} operation={} status={} elapsedMs={} traceId={} model={}",
                    endpoint, operation, 200, elapsedMs, traceId, model);
            return content;
        } catch (OpenAiCompatibleHttpException ex) {
            throw new AppException(ErrorCode.SERVICE_UNAVAILABLE,
                    "AI provider returned HTTP " + ex.httpStatus + ": " + ex.getMessage());
        } catch (ResourceAccessException ex) {
            String detail = isTimeout(ex)
                    ? "AI request timed out after %d ms".formatted(readTimeoutMs)
                    : summarizeTransportError(ex);
            throw new AppException(ErrorCode.SERVICE_UNAVAILABLE, detail);
        } catch (RestClientException ex) {
            String detail = isTimeout(ex)
                    ? "AI request timed out after %d ms".formatted(readTimeoutMs)
                    : "AI provider returned invalid response: " + safeMessage(ex);
            throw new AppException(ErrorCode.SERVICE_UNAVAILABLE, detail);
        }
    }

    private String post(String endpoint, String traceId, Map<String, Object> payload) {
        return restClient.post()
                .uri(endpoint)
                .headers(headers -> applyCommonHeaders(headers, traceId))
                .body(payload)
                .retrieve()
                .onStatus(status -> status.isError(), (req, res) -> {
                    String responseBody = readBody(res);
                    throw new OpenAiCompatibleHttpException(
                            res.getStatusCode().value(),
                            summarizeRemoteError(responseBody)
                    );
                })
                .body(String.class);
    }

    /** True when the reply stopped because it hit max_tokens. */
    static boolean cutOffForLength(String body) {
        return LENGTH_FINISH.matcher(body).find();
    }

    private Map<String, Object> buildChatRequest(String taskPrompt, String model, double temperature, int maxTokens) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("model", model);
        payload.put("messages", List.of(
                Map.of("role", "system", "content", systemInstruction()),
                Map.of("role", "user", "content", taskPrompt)
        ));
        payload.put("temperature", temperature);
        payload.put("max_tokens", maxTokens);
        payload.put("stream", true);
        return payload;
    }

    private Map<String, Object> buildRepairChatRequest(String malformedPayload) {
        String instruction = repairInstruction();
        String prompt = repairPrompt(malformedPayload);
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("model", model);
        payload.put("messages", List.of(
                Map.of("role", "system", "content", instruction),
                Map.of("role", "user", "content", prompt)
        ));
        payload.put("temperature", DEFAULT_TEMPERATURE);
        payload.put("max_tokens", Math.min(maxTokens, 4096));
        payload.put("stream", true);
        return payload;
    }

    private String renderPrompt(String name, String requestJson) {
        String rendered = promptTemplateLoader.render(name, Map.of("requestJson", requestJson));
        return rendered != null && !rendered.isBlank() ? rendered : fallbackPrompt(name, requestJson);
    }

    private String renderSlideContentPrompt(String requestJson) {
        String rules = promptTemplateLoader.load("slide-diagram-svg-rules");
        String rendered = promptTemplateLoader.render("slide-content-prompt",
                Map.of("requestJson", requestJson, "diagramRules", rules == null ? "" : rules));
        return rendered != null && !rendered.isBlank() ? rendered : fallbackPrompt("slide-content-prompt", requestJson);
    }

    private String systemInstruction() {
        String loaded = promptTemplateLoader.load("json-only-instruction");
        return loaded != null && !loaded.isBlank() ? loaded : FALLBACK_JSON_ONLY_INSTRUCTION;
    }

    private String repairInstruction() {
        String loaded = promptTemplateLoader.load("json-repair-instruction");
        return loaded != null && !loaded.isBlank() ? loaded : FALLBACK_JSON_REPAIR_INSTRUCTION;
    }

    private String repairPrompt(String rawOutput) {
        String loaded = promptTemplateLoader.render("json-repair-prompt", Map.of("rawOutput", rawOutput));
        return loaded != null && !loaded.isBlank() ? loaded : FALLBACK_JSON_REPAIR_PROMPT.replace("{{rawOutput}}", rawOutput);
    }

    private String fallbackPrompt(String name, String requestJson) {
        return switch (name) {
            case "understand-prompt" ->
                    "任务：把 instruction 理解成后端可消费的结构化参数。请求数据：\n" + requestJson;
            case "slide-outline-prompt" ->
                    "任务：基于教学上下文生成课件页大纲 JSON（outline.slides[].layout/title/points/notes）。请求数据：\n" + requestJson;
            case "slide-content-prompt" ->
                    "任务：为 outlineSlide 生成一页课件的插槽内容 JSON（slide.layout/title/slots/notes）。请求数据：\n" + requestJson;
            case "game-prompt" ->
                    "任务：基于教学上下文生成可直接用于小游戏渲染器的 JSON 规格。请求数据：\n" + requestJson;
            case "animation-prompt" ->
                    "任务：基于教学上下文生成可直接用于 CSS 动画渲染器的 JSON 规格。请求数据：\n" + requestJson;
            case "interactive-prompt" ->
                    "任务：基于教学上下文生成互动资源草稿。请求数据：\n" + requestJson;
            default -> "任务：基于以下数据生成教学内容。请求数据：\n" + requestJson;
        };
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
                "provider=openai-compatible",
                "model=" + model,
                "endpoint=" + endpoint,
                "elapsedMs=" + elapsedMs,
                "timeoutMs=" + timeoutMs
        );
    }

    /**
     * Requests are sent with stream=true: proxies in front of some gateways cut a silent
     * request at ~30s (HTTP 524), while a stream keeps bytes flowing. Servers that ignore
     * the flag still answer with a plain chat.completion body, handled by the JSON path.
     */
    private static boolean isEventStream(String body) {
        String head = body.stripLeading();
        return head.startsWith("data:") || head.startsWith(":");
    }

    private String assembleStreamContent(String body) {
        StringBuilder content = new StringBuilder();
        int chunks = 0;
        int reasoning = 0;
        String finish = null;
        for (String line : body.split("\\r?\\n")) {
            if (!line.startsWith("data:")) {
                continue;
            }
            String data = line.substring(5).trim();
            if (data.isEmpty() || "[DONE]".equals(data)) {
                continue;
            }
            try {
                JsonNode choice = objectMapper.readTree(data).path("choices").path(0);
                chunks++;
                JsonNode text = choice.path("delta").path("content");
                if (text.isTextual()) {
                    content.append(text.asText());
                }
                reasoning += choice.path("delta").path("reasoning_content").asText("").length();
                if (choice.path("finish_reason").isTextual()) {
                    finish = choice.path("finish_reason").asText();
                }
            } catch (JsonProcessingException ex) {
                log.warn("AI openai-compatible stream chunk skipped reason={}", ex.getOriginalMessage());
            }
        }
        if (content.isEmpty()) {
            // Says why a stream had no answer: cut off (no finish), out of tokens while reasoning (length), ...
            log.warn("AI openai-compatible stream had no content chunks={} reasoningChars={} finishReason={} bodyChars={}",
                    chunks, reasoning, finish, body.length());
        }
        return content.toString();
    }

    private String extractMessageContent(String body) {
        if (isEventStream(body)) {
            return assembleStreamContent(body);
        }
        try {
            JsonNode root = objectMapper.readTree(body);
            JsonNode contentNode = root.path("choices").path(0).path("message").path("content");
            if (contentNode.isTextual()) {
                return contentNode.asText();
            }
            if (contentNode.isArray()) {
                StringBuilder builder = new StringBuilder();
                for (JsonNode item : contentNode) {
                    if (item == null || item.isNull()) {
                        continue;
                    }
                    JsonNode text = item.get("text");
                    if (text != null && !text.isNull()) {
                        builder.append(text.asText());
                    } else if (item.isTextual()) {
                        builder.append(item.asText());
                    }
                }
                return builder.toString();
            }
            return null;
        } catch (Exception ex) {
            return null;
        }
    }

    private String extractJsonPayload(String content) {
        String sanitized = content == null ? "" : content
                .replaceAll("(?s)<think>.*?</think>", "")
                .trim();
        if (sanitized.startsWith("```")) {
            sanitized = sanitized.replaceFirst("^```(?:json)?\\s*", "");
            sanitized = sanitized.replaceFirst("\\s*```\\s*$", "");
        }
        int firstBrace = sanitized.indexOf('{');
        int lastBrace = sanitized.lastIndexOf('}');
        if (firstBrace >= 0 && lastBrace > firstBrace) {
            sanitized = sanitized.substring(firstBrace, lastBrace + 1);
        }
        return sanitized.trim();
    }

    private <Resp> Resp readResponse(String operation,
                                     String endpoint,
                                     String traceId,
                                     String content,
                                     Class<Resp> responseType) throws JsonProcessingException {
        String payload = extractJsonPayload(content);
        try {
            return objectMapper.readValue(payload, responseType);
        } catch (JsonProcessingException firstEx) {
            String repairedPayload = repairJsonPayload(operation, endpoint, traceId, payload);
            if (hasText(repairedPayload)) {
                try {
                    return objectMapper.readValue(repairedPayload, responseType);
                } catch (JsonProcessingException repairEx) {
                    firstEx.addSuppressed(repairEx);
                }
            }
            throw firstEx;
        }
    }

    private String repairJsonPayload(String operation, String endpoint, String traceId, String malformedPayload) {
        if (!hasText(malformedPayload)) {
            return null;
        }
        long startedAt = System.nanoTime();
        try {
            String body = restClient.post()
                    .uri(endpoint)
                    .headers(headers -> applyCommonHeaders(headers, traceId))
                    .body(buildRepairChatRequest(malformedPayload))
                    .retrieve()
                    .onStatus(status -> status.isError(), (req, res) -> {
                        String responseBody = readBody(res);
                        throw new OpenAiCompatibleHttpException(
                                res.getStatusCode().value(),
                                summarizeRemoteError(responseBody)
                        );
                    })
                    .body(String.class);
            long elapsedMs = elapsedMs(startedAt);
            if (!hasText(body)) {
                log.warn("AI openai-compatible repair empty endpoint={} operation={} elapsedMs={} traceId={}",
                        endpoint, operation, elapsedMs, traceId);
                return null;
            }
            String repairedContent = extractMessageContent(body);
            if (!hasText(repairedContent)) {
                log.warn("AI openai-compatible repair invalid endpoint={} operation={} elapsedMs={} traceId={} reason=no-message-content",
                        endpoint, operation, elapsedMs, traceId);
                return null;
            }
            log.info("AI openai-compatible repair succeeded endpoint={} operation={} elapsedMs={} traceId={}",
                    endpoint, operation, elapsedMs, traceId);
            return extractJsonPayload(repairedContent);
        } catch (OpenAiCompatibleHttpException ex) {
            long elapsedMs = elapsedMs(startedAt);
            log.warn("AI openai-compatible repair failed endpoint={} operation={} status={} elapsedMs={} traceId={} reason={}",
                    endpoint, operation, ex.httpStatus, elapsedMs, traceId, ex.getMessage());
            return null;
        } catch (RestClientException ex) {
            long elapsedMs = elapsedMs(startedAt);
            String detail = isTimeout(ex)
                    ? "AI OpenAI compatible repair timed out after %d ms".formatted(readTimeoutMs)
                    : safeMessage(ex);
            log.warn("AI openai-compatible repair invalid endpoint={} operation={} elapsedMs={} traceId={} reason={}",
                    endpoint, operation, elapsedMs, traceId, detail);
            return null;
        }
    }

    private String writeJson(Object value) {
        try {
            return objectMapper.writerWithDefaultPrettyPrinter().writeValueAsString(value);
        } catch (JsonProcessingException ex) {
            return String.valueOf(value);
        }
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
            return "AI OpenAI compatible request timed out after %d ms".formatted(readTimeoutMs);
        }
        Throwable root = rootCause(ex);
        if (root instanceof ConnectException) {
            return "AI OpenAI compatible provider is unreachable: " + truncate(root.getMessage());
        }
        return "AI OpenAI compatible provider is unreachable: " + truncate(safeMessage(root));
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

    private double normalizeTemperature(double configured) {
        if (configured >= 0.0d && configured <= 1.0d) {
            return configured;
        }
        return DEFAULT_TEMPERATURE;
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

    private static final class OpenAiCompatibleHttpException extends RuntimeException {
        private final int httpStatus;

        private OpenAiCompatibleHttpException(int httpStatus, String message) {
            super(message);
            this.httpStatus = httpStatus;
        }
    }
}
