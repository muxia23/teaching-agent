package com.teachingagent.generation.renderer;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.teachingagent.common.error.ErrorCode;
import com.teachingagent.common.exception.AppException;

import java.io.IOException;
import java.util.List;

/**
 * Reads COURSEWARE_DECK_JSON sources and writes COURSEWARE_SVG_PAGES payloads.
 */
final class SlideDeckJson {

    static final String PAGES_MIME_TYPE = "application/json";

    private SlideDeckJson() {
    }

    static JsonNode readDeck(ObjectMapper objectMapper, byte[] content) {
        JsonNode deck;
        try {
            deck = objectMapper.readTree(content);
        } catch (IOException ex) {
            throw new AppException(ErrorCode.VALIDATION_ERROR, "课件 deck JSON 无法解析: " + ex.getMessage());
        }
        if (deck == null || !deck.path("slides").isArray() || deck.path("slides").isEmpty()) {
            throw new AppException(ErrorCode.VALIDATION_ERROR, "课件 deck JSON 缺少 slides");
        }
        return deck;
    }

    static String deckTitle(JsonNode deck, String fallback) {
        String title = deck.path("deckTitle").asText(deck.path("title").asText(""));
        return title.isBlank() ? (fallback == null || fallback.isBlank() ? "Slides" : fallback) : title;
    }

    static byte[] pagesJson(ObjectMapper objectMapper, List<String> svgs) {
        ObjectNode root = objectMapper.createObjectNode();
        ArrayNode pages = root.putArray("pages");
        for (int i = 0; i < svgs.size(); i++) {
            ObjectNode page = pages.addObject();
            page.put("index", i + 1);
            page.put("svg", svgs.get(i));
        }
        try {
            return objectMapper.writeValueAsBytes(root);
        } catch (IOException ex) {
            throw new AppException(ErrorCode.INTERNAL_ERROR, "无法序列化课件预览页");
        }
    }
}
