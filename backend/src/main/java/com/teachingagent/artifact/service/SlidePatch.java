package com.teachingagent.artifact.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Element-level edits of a slide deck in the report's {@code Patch.v1} contract, executed like
 * {@code apply_patch} in {@code ai-service/scripts/common.py}.
 *
 * <p>Every slide has a stable {@code id}; its elements are {@code <slideId>:title},
 * {@code <slideId>:notes} and {@code <slideId>:slots.<name>}, each with one field, {@code content}.
 * The deck carries a {@code version} that grows by one with every applied change. A patch is
 * <pre>{"schema_version":"Patch.v1","base_version":3,"status":"apply","operations":[
 *   {"op":"replace","slide_id":"sl_…","element_id":"sl_…:slots.body","field":"content",
 *    "old_value_hash":"&lt;sha256 of the current value&gt;","value":[…]}],
 *  "proposed_operations":[],"blocked_ids":[]}</pre>
 * and is applied only when its base version is the deck's version, every element exists on the named
 * slide, is not locked and is among the allowed changes, no element is written twice, the new value has
 * the old value's JSON type, and every old-value hash still matches. Otherwise nothing changes and
 * {@link Rejected} names the first failed check.
 *
 * <p>Locks: a slide with {@code "locked": true} is locked whole; {@code "lockedParts"} lists locked
 * parts ({@code title}, {@code notes}, {@code slots.<name>}).
 */
public final class SlidePatch {

    public static final String SCHEMA = "Patch.v1";
    public static final String FIELD = "content";
    static final String VERSION = "version";
    static final String SLIDE_ID = "id";
    static final String LOCKED = "locked";
    static final String LOCKED_PARTS = "lockedParts";

    private SlidePatch() {
    }

    /** Why a patch was not applied: {@code stale_version}, {@code locked}, {@code stale_value}, … */
    public static final class Rejected extends RuntimeException {
        private final String reason;

        Rejected(String reason, String detail) {
            super(detail);
            this.reason = reason;
        }

        public String reason() {
            return reason;
        }
    }

    /**
     * Gives the deck a version and every slide an id where they are missing. Missing ids come from the
     * slide's position ({@code sl_3}), so an unsaved deck gets the same ids every time it is read; once a
     * change is saved they stay with their slides.
     */
    static void ensureIds(ObjectNode deck) {
        if (!deck.path(VERSION).isIntegralNumber()) {
            deck.put(VERSION, 0);
        }
        Set<String> taken = new HashSet<>();
        deck.path("slides").forEach(slide -> taken.add(slide.path(SLIDE_ID).asText("")));
        int position = 0;
        for (JsonNode slide : deck.path("slides")) {
            position++;
            if (slide.isObject() && slide.path(SLIDE_ID).asText("").isBlank()) {
                String id = "sl_" + position;
                for (int n = 2; taken.contains(id); n++) {
                    id = "sl_" + position + "_" + n;
                }
                taken.add(id);
                ((ObjectNode) slide).put(SLIDE_ID, id);
            }
        }
    }

    static int version(JsonNode deck) {
        return deck.path(VERSION).asInt(0);
    }

    /** The element id of {@code part} ({@code title}, {@code notes} or a slot name) on a slide. */
    public static String elementId(JsonNode slide, String part) {
        String key = "title".equals(part) || "notes".equals(part) ? part : "slots." + part;
        return slide.path(SLIDE_ID).asText() + ":" + key;
    }

    /** Element id to current value for every element of the slide. */
    static Map<String, JsonNode> elements(JsonNode slide) {
        Map<String, JsonNode> elements = new LinkedHashMap<>();
        String id = slide.path(SLIDE_ID).asText();
        elements.put(id + ":title", slide.path("title"));
        slide.path("slots").fields().forEachRemaining(slot -> elements.put(id + ":slots." + slot.getKey(), slot.getValue()));
        elements.put(id + ":notes", slide.has("notes") ? slide.get("notes") : JsonNodeFactory.instance.textNode(""));
        return elements;
    }

    /** Element id to the hash of its current value, for the model to copy into {@code old_value_hash}. */
    static Map<String, String> hashes(ObjectMapper json, JsonNode slide) {
        Map<String, String> hashes = new LinkedHashMap<>();
        elements(slide).forEach((id, value) -> hashes.put(id, digest(json, value)));
        return hashes;
    }

    /** Whether an element is locked, by its slide's lock or its own. */
    static boolean locked(JsonNode slide, String elementId) {
        if (slide.path(LOCKED).asBoolean(false)) {
            return true;
        }
        String part = elementId.substring(elementId.indexOf(':') + 1);
        for (JsonNode locked : slide.path(LOCKED_PARTS)) {
            if (part.equals(locked.asText())) {
                return true;
            }
        }
        return false;
    }

    /** Locks or unlocks a part ({@code title}, {@code notes}, {@code slots.<name>}), or the whole slide when null. */
    static void lock(ObjectNode slide, String part, boolean lock) {
        if (part == null || part.isBlank() || "all".equals(part)) {
            if (lock) {
                slide.put(LOCKED, true);
            } else {
                slide.remove(LOCKED);
                slide.remove(LOCKED_PARTS);
            }
            return;
        }
        String key = "title".equals(part) || "notes".equals(part) || part.startsWith("slots.") ? part : "slots." + part;
        Set<String> parts = new java.util.LinkedHashSet<>();
        slide.path(LOCKED_PARTS).forEach(node -> parts.add(node.asText()));
        if (lock) {
            parts.add(key);
        } else {
            parts.remove(key);
        }
        if (parts.isEmpty()) {
            slide.remove(LOCKED_PARTS);
        } else {
            ArrayNode list = slide.putArray(LOCKED_PARTS);
            parts.forEach(list::add);
        }
    }

    /**
     * Applies {@code patch} to {@code deck} in place when every check passes, raising the version by one
     * if it changed anything. {@code allowed} holds {@code elementId + "/" + field} pairs.
     */
    static void apply(ObjectMapper json, ObjectNode deck, JsonNode patch, Set<String> allowed) {
        if (!SCHEMA.equals(patch.path("schema_version").asText())) {
            throw new Rejected("invalid_operation", "The change is not a " + SCHEMA + " patch.");
        }
        if ("requires_unlock".equals(patch.path("status").asText())) {
            throw new Rejected("locked", "That part of the slide is locked. Unlock it first.");
        }
        if (patch.path("base_version").asInt(-1) != version(deck)) {
            throw new Rejected("stale_version", "The slides changed since this edit was prepared. Try again.");
        }
        Map<String, ObjectNode> slideOf = new LinkedHashMap<>();
        deck.path("slides").forEach(slide -> elements(slide).keySet().forEach(id -> slideOf.put(id, (ObjectNode) slide)));
        ObjectNode working = deck.deepCopy();
        Map<String, ObjectNode> workingSlides = new LinkedHashMap<>();
        working.path("slides").forEach(slide -> workingSlides.put(slide.path(SLIDE_ID).asText(), (ObjectNode) slide));
        Set<String> seen = new HashSet<>();
        List<JsonNode> operations = patch.path("operations").isArray() ? toList(patch.path("operations")) : List.of();
        for (JsonNode op : operations) {
            String elementId = op.path("element_id").asText();
            String field = op.path("field").asText();
            ObjectNode slide = slideOf.get(elementId);
            if (slide == null) {
                throw new Rejected("unknown_id", "The slides have no element " + elementId + ".");
            }
            if (!op.path("slide_id").asText().equals(slide.path(SLIDE_ID).asText())) {
                throw new Rejected("wrong_slide", "Element " + elementId + " is not on slide " + op.path("slide_id").asText() + ".");
            }
            if (locked(slide, elementId)) {
                throw new Rejected("locked", "That part of the slide is locked. Unlock it first.");
            }
            if (!allowed.contains(elementId + "/" + field)) {
                throw new Rejected("outside_allowed_fields", "The edit reached outside the part you chose.");
            }
            if (!seen.add(elementId + "/" + field)) {
                throw new Rejected("duplicate_write", "The edit wrote " + elementId + " twice.");
            }
            JsonNode current = elements(slide).get(elementId);
            JsonNode value = op.path("value");
            if (!"replace".equals(op.path("op").asText()) || !FIELD.equals(field) || value.isMissingNode()
                    || value.getNodeType() != current.getNodeType()) {
                throw new Rejected("invalid_operation", "The edit to " + elementId + " is not a valid replacement.");
            }
            if (!digest(json, current).equals(op.path("old_value_hash").asText())) {
                throw new Rejected("stale_value", "That part changed since this edit was prepared. Try again.");
            }
            write(workingSlides.get(slide.path(SLIDE_ID).asText()), elementId, value.deepCopy());
        }
        if (!operations.isEmpty()) {
            working.put(VERSION, version(deck) + 1);
        }
        deck.removeAll();
        deck.setAll(working);
    }

    private static void write(ObjectNode slide, String elementId, JsonNode value) {
        String part = elementId.substring(elementId.indexOf(':') + 1);
        if (part.startsWith("slots.")) {
            ((ObjectNode) slide.path("slots")).set(part.substring("slots.".length()), value);
        } else {
            slide.set(part, value);
        }
    }

    private static List<JsonNode> toList(JsonNode array) {
        List<JsonNode> list = new java.util.ArrayList<>();
        array.forEach(list::add);
        return list;
    }

    /** SHA-256 of the value's compact JSON, as {@code digest} in the Python runtime. */
    static String digest(ObjectMapper json, JsonNode value) {
        try {
            byte[] bytes = json.writeValueAsString(value).getBytes(StandardCharsets.UTF_8);
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (JsonProcessingException | NoSuchAlgorithmException ex) {
            throw new IllegalStateException(ex);
        }
    }
}
