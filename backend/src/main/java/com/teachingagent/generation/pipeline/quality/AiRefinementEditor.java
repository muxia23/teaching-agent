package com.teachingagent.generation.pipeline.quality;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.teachingagent.ai.provider.OpenAiCompatibleAiGenerationProvider;
import com.teachingagent.generation.pipeline.prompt.PromptTemplateLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.Map;

@Component
@ConditionalOnProperty(prefix = "app.providers", name = "ai", havingValue = "openai-compatible")
public class AiRefinementEditor implements RefinementEditor {

    private static final Logger log = LoggerFactory.getLogger(AiRefinementEditor.class);

    private final OpenAiCompatibleAiGenerationProvider provider;
    private final PromptTemplateLoader promptLoader;
    private final ObjectMapper objectMapper;

    public AiRefinementEditor(OpenAiCompatibleAiGenerationProvider provider,
                              PromptTemplateLoader promptLoader,
                              ObjectMapper objectMapper) {
        this.provider = provider;
        this.promptLoader = promptLoader;
        this.objectMapper = objectMapper;
    }

    @Override
    public String refine(String contentType, String originalOutput, QualityReport report) {
        return refine(contentType, originalOutput, report, Map.of());
    }

    @Override
    public String refine(String contentType, String originalOutput, QualityReport report, Map<String, String> contextHints) {
        long startedAt = System.nanoTime();
        String system = systemPrompt();
        String user = userPrompt(contentType, originalOutput, report, contextHints);
        String content = provider.rawChatCompletion("refinement", system, user);
        String payload = extractPayload(content, contentType);
        long elapsedMs = java.time.Duration.ofNanos(System.nanoTime() - startedAt).toMillis();
        log.info("AiRefinementEditor completed contentType={} issues={} elapsedMs={}",
                contentType, report.getIssues().size(), elapsedMs);
        return payload;
    }

    private String systemPrompt() {
        String loaded = promptLoader.load("refiner-system-instruction");
        return hasText(loaded) ? loaded : fallbackSystemInstruction();
    }

    private String userPrompt(String contentType, String originalOutput, QualityReport report, Map<String, String> contextHints) {
        Map<String, String> vars = new HashMap<>();
        vars.put("contentType", contentType);
        vars.put("originalOutput", originalOutput);
        vars.put("issuesJson", writeIssues(report));
        vars.put("contextHints", formatContextHints(contextHints));
        String loaded = promptLoader.render("refiner-prompt", vars);
        return hasText(loaded) ? loaded : fallbackUserPrompt(contentType, originalOutput, report, contextHints);
    }

    private String formatContextHints(Map<String, String> contextHints) {
        if (contextHints == null || contextHints.isEmpty()) {
            return "无";
        }
        StringBuilder sb = new StringBuilder();
        contextHints.forEach((k, v) -> sb.append(k).append("：").append(v).append("\n"));
        return sb.toString().trim();
    }

    private String writeIssues(QualityReport report) {
        try {
            return objectMapper.writeValueAsString(report.getIssues());
        } catch (JsonProcessingException ex) {
            return report.getIssues().toString();
        }
    }

    private String extractPayload(String content, String contentType) {
        if (contentType == null) {
            return content;
        }
        if (contentType.endsWith("-json")) {
            return extractJsonPayload(content);
        }
        return content;
    }

    private String extractJsonPayload(String content) {
        String sanitized = content == null ? "" : content.trim();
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

    private String fallbackSystemInstruction() {
        return "你是一个教学产物的精修编辑。请只修复指出的问题，不要改动其他部分。";
    }

    private String fallbackUserPrompt(String contentType, String originalOutput, QualityReport report, Map<String, String> contextHints) {
        String hints = formatContextHints(contextHints);
        return "产物类型：" + contentType + "\n"
                + "上下文：" + hints + "\n"
                + "问题：" + report.getIssues() + "\n"
                + "原始输出：\n" + originalOutput + "\n"
                + "请修复后输出完整内容。";
    }

    private boolean hasText(String value) {
        return value != null && !value.isBlank();
    }
}
