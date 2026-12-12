package com.teachingagent.mcp.common;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.nio.charset.StandardCharsets;

@Component
@Profile("mcp")
public class JsonSpecSupport {

    private final ObjectMapper objectMapper;

    public JsonSpecSupport(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    public String normalizeJsonSpec(String fieldName, String rawContent, int maxBytes) {
        if (!StringUtils.hasText(rawContent) || rawContent.trim().isEmpty()) {
            throw new McpToolException(fieldName + " 不能为空");
        }

        JsonNode node;
        try {
            node = objectMapper.readTree(rawContent);
        } catch (JsonProcessingException ex) {
            throw new McpToolException(fieldName + " 不是合法 JSON: " + safeText(ex.getOriginalMessage()), ex);
        }

        try {
            String normalized = objectMapper.writeValueAsString(node);
            int size = normalized.getBytes(StandardCharsets.UTF_8).length;
            if (size > maxBytes) {
                throw new McpToolException(fieldName + " 超出限制，当前大小为 %d bytes，最大允许 %d bytes"
                        .formatted(size, maxBytes));
            }
            return normalized;
        } catch (JsonProcessingException ex) {
            throw new McpToolException(fieldName + " JSON 规范化失败: " + safeText(ex.getOriginalMessage()), ex);
        }
    }

    private String safeText(String value) {
        if (!StringUtils.hasText(value)) {
            return "unknown";
        }
        return value.replaceAll("\\s+", " ").trim();
    }
}
