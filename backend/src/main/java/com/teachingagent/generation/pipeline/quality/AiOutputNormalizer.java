package com.teachingagent.generation.pipeline.quality;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.springframework.stereotype.Component;


@Component
public class AiOutputNormalizer {

    private final ObjectMapper objectMapper;

    public AiOutputNormalizer(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    public JsonNode normalizeGameSpec(JsonNode spec) {
        if (spec == null || !spec.isObject()) {
            return spec;
        }
        ObjectNode copy = spec.deepCopy();
        if (!copy.has("settings") || copy.get("settings").isNull()) {
            copy.set("settings", objectMapper.createObjectNode());
        }
        ObjectNode settings = (ObjectNode) copy.get("settings");
        if (!settings.has("timeLimit") || settings.get("timeLimit").isNull()) {
            settings.put("timeLimit", 120);
        }
        if (!settings.has("showScore") || settings.get("showScore").isNull()) {
            settings.put("showScore", true);
        }
        if (!settings.has("shuffleQuestions") || settings.get("shuffleQuestions").isNull()) {
            settings.put("shuffleQuestions", false);
        }
        if (!settings.has("passingScore") || settings.get("passingScore").isNull()) {
            settings.put("passingScore", 60);
        }
        return copy;
    }

    public JsonNode normalizeAnimationSpec(JsonNode spec) {
        if (spec == null || !spec.isObject()) {
            return spec;
        }
        ObjectNode copy = spec.deepCopy();
        if (!copy.has("settings") || copy.get("settings").isNull()) {
            copy.set("settings", objectMapper.createObjectNode());
        }
        ObjectNode settings = (ObjectNode) copy.get("settings");
        if (!settings.has("loop") || settings.get("loop").isNull()) {
            settings.put("loop", false);
        }
        if (!settings.has("autoplay") || settings.get("autoplay").isNull()) {
            settings.put("autoplay", true);
        }
        if (!settings.has("backgroundColor") || settings.get("backgroundColor").isNull()) {
            settings.put("backgroundColor", "#f5efe6");
        }
        if (copy.has("elements") && copy.get("elements").isArray()) {
            ArrayNode elements = (ArrayNode) copy.get("elements");
            for (int i = 0; i < elements.size(); i++) {
                JsonNode element = elements.get(i);
                if (element == null || !element.isObject()) {
                    continue;
                }
                ObjectNode el = (ObjectNode) element;
                if (!el.has("duration") || el.get("duration").isNull()) {
                    el.put("duration", "0.8s");
                }
                if (!el.has("delay") || el.get("delay").isNull()) {
                    el.put("delay", "0s");
                }
                if (!el.has("easing") || el.get("easing").isNull()) {
                    el.put("easing", "ease-out");
                }
            }
        }
        return copy;
    }

}
