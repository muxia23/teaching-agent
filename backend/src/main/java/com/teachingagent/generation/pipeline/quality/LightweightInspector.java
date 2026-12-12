package com.teachingagent.generation.pipeline.quality;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.networknt.schema.JsonSchema;
import com.networknt.schema.JsonSchemaFactory;
import com.networknt.schema.SpecVersion;
import com.networknt.schema.ValidationMessage;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

@Component
public class LightweightInspector implements QualityInspector {

    private static final Set<String> SUPPORTED_GAME_TYPES = Set.of(
            "DRAG_MATCH", "MULTIPLE_CHOICE", "SINGLE_CHOICE", "FILL_BLANK", "ORDER_SORT"
    );
    private static final Set<String> SUPPORTED_ANIMATION_TYPES = Set.of("ENTRANCE", "EXIT", "ATTENTION", "BACKGROUND");
    private static final Set<String> SUPPORTED_ANIMATIONS = Set.of(
            "fadeIn", "fadeInUp", "fadeInDown", "slideInLeft", "slideInRight", "bounce", "pulse", "shake"
    );

    private final ObjectMapper objectMapper;
    private final JsonSchema gameSchema;
    private final JsonSchema animationSchema;

    public LightweightInspector(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
        this.gameSchema = loadSchema("ai-generation/schemas/game-spec.json");
        this.animationSchema = loadSchema("ai-generation/schemas/animation-spec.json");
    }

    @Override
    public QualityReport inspectGameSpec(JsonNode spec) {
        List<String> issues = new ArrayList<>();
        int score = 100;
        if (spec == null || !spec.isObject()) {
            return new QualityReport(false, 0, "game spec 必须是 JSON object", List.of("spec is null or not an object"));
        }
        Set<ValidationMessage> schemaErrors = gameSchema.validate(spec);
        for (ValidationMessage msg : schemaErrors) {
            issues.add(msg.getMessage());
            score -= 10;
        }

        String gameType = textValue(spec.get("gameType"));
        if (gameType != null && !SUPPORTED_GAME_TYPES.contains(gameType)) {
            issues.add("不支持的 gameType: " + gameType);
            score -= 20;
        }

        JsonNode items = spec.get("items");
        if (items != null && items.isArray()) {
            for (int i = 0; i < items.size(); i++) {
                JsonNode item = items.get(i);
                if (item == null || !item.isObject()) {
                    issues.add("items[" + i + "] 必须是 object");
                    score -= 10;
                    continue;
                }
                if (!"FILL_BLANK".equals(gameType)) {
                    JsonNode options = item.get("options");
                    if (options == null || !options.isArray() || options.isEmpty()) {
                        issues.add("items[" + i + "].options 不能为空");
                        score -= 10;
                    }
                }
                JsonNode correctAnswer = item.get("correctAnswer");
                if (correctAnswer == null || correctAnswer.isNull()
                        || (correctAnswer.isTextual() && correctAnswer.asText().isBlank())
                        || (correctAnswer.isArray() && correctAnswer.isEmpty())) {
                    issues.add("items[" + i + "].correctAnswer 不能为空");
                    score -= 10;
                }
            }
        }

        return buildReport(score, issues, "game spec");
    }

    @Override
    public QualityReport inspectAnimationSpec(JsonNode spec) {
        List<String> issues = new ArrayList<>();
        int score = 100;
        if (spec == null || !spec.isObject()) {
            return new QualityReport(false, 0, "animation spec 必须是 JSON object", List.of("spec is null or not an object"));
        }
        Set<ValidationMessage> schemaErrors = animationSchema.validate(spec);
        for (ValidationMessage msg : schemaErrors) {
            issues.add(msg.getMessage());
            score -= 10;
        }

        String animationType = textValue(spec.get("animationType"));
        if (animationType != null && !SUPPORTED_ANIMATION_TYPES.contains(animationType)) {
            issues.add("不支持的 animationType: " + animationType);
            score -= 20;
        }

        JsonNode elements = spec.get("elements");
        if (elements != null && elements.isArray()) {
            for (int i = 0; i < elements.size(); i++) {
                JsonNode element = elements.get(i);
                if (element == null || !element.isObject()) {
                    issues.add("elements[" + i + "] 必须是 object");
                    score -= 10;
                    continue;
                }
                String animation = textValue(element.get("animation"));
                if (animation != null && !SUPPORTED_ANIMATIONS.contains(animation)) {
                    issues.add("elements[" + i + "] 不支持的 animation: " + animation);
                    score -= 10;
                }
                if ((textValue(element.get("id")) == null || textValue(element.get("id")).isBlank())
                        && (textValue(element.get("selector")) == null || textValue(element.get("selector")).isBlank())) {
                    issues.add("elements[" + i + "] 至少需要 id 或 selector");
                    score -= 10;
                }
            }
        }

        return buildReport(score, issues, "animation spec");
    }

    private JsonSchema loadSchema(String path) {
        ClassPathResource resource = new ClassPathResource(path);
        JsonSchemaFactory factory = JsonSchemaFactory.getInstance(SpecVersion.VersionFlag.V202012);
        try (InputStream is = resource.getInputStream()) {
            return factory.getSchema(new String(is.readAllBytes(), StandardCharsets.UTF_8));
        } catch (IOException ex) {
            throw new IllegalStateException("Failed to load JSON schema: " + path, ex);
        }
    }

    private String textValue(JsonNode node) {
        if (node == null || node.isNull()) {
            return null;
        }
        return node.isTextual() ? node.asText() : node.toString();
    }

    private QualityReport buildReport(int score, List<String> issues, String label) {
        int normalizedScore = Math.max(0, score);
        boolean passed = issues.isEmpty();
        String summary = passed ? label + " 检查通过" : label + " 检查未通过，发现 " + issues.size() + " 个问题";
        return new QualityReport(passed, normalizedScore, summary, issues);
    }
}
