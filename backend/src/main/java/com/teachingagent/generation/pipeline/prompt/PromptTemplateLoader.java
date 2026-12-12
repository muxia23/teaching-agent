package com.teachingagent.generation.pipeline.prompt;

import com.teachingagent.common.error.ErrorCode;
import com.teachingagent.common.exception.AppException;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Component
public class PromptTemplateLoader {

    private static final String BASE_PATH = "ai-generation/prompts/";
    private final Map<String, String> cache = new ConcurrentHashMap<>();

    public String load(String name) {
        return cache.computeIfAbsent(name, this::read);
    }

    public String render(String name, Map<String, String> variables) {
        String template = load(name);
        if (template == null || template.isBlank()) {
            return null;
        }
        String result = template;
        for (Map.Entry<String, String> entry : variables.entrySet()) {
            result = result.replace("{{" + entry.getKey() + "}}", entry.getValue());
        }
        return result;
    }

    private String read(String name) {
        String path = BASE_PATH + name + ".md";
        Resource resource = new ClassPathResource(path);
        if (!resource.exists()) {
            throw new AppException(
                    ErrorCode.INTERNAL_ERROR,
                    "Prompt template not found: " + path
            );
        }
        try {
            return resource.getContentAsString(StandardCharsets.UTF_8);
        } catch (IOException ex) {
            throw new AppException(
                    ErrorCode.INTERNAL_ERROR,
                    "Failed to read prompt template: " + path + ": " + ex.getMessage()
            );
        }
    }
}
