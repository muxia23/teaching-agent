package com.teachingagent.ai.ranking;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Client of the trained reward model service ({@code ai-service/scripts/serve_reward.py}: Qwen3-4B
 * with the conditional RM adapter). It sends the teacher's request and the candidate slides in the
 * shape the reward model was trained on and gets back the scalar of the reward head for each.
 */
final class RewardModelClient {

    private final RestClient http;
    private final ObjectMapper json;

    RewardModelClient(String url, String token, int timeoutMs, ObjectMapper json) {
        this.json = json;
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofMillis(Math.min(5000, timeoutMs)));
        factory.setReadTimeout(Duration.ofMillis(timeoutMs));
        RestClient.Builder builder = RestClient.builder()
                .baseUrl(url.replaceAll("/+$", ""))
                .requestFactory(factory)
                .defaultHeader(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE);
        if (token != null && !token.isBlank()) {
            builder.defaultHeader(HttpHeaders.AUTHORIZATION, "Bearer " + token);
        }
        this.http = builder.build();
    }

    /** Raw reward-head scalars, one per option (higher is better). */
    List<Double> score(String topic, String instruction, List<String> preferences, JsonNode before,
                       List<JsonNode> options) {
        ObjectNode body = json.createObjectNode();
        ObjectNode prompt = body.putObject("prompt");
        prompt.put("course_id", "");
        prompt.put("confirmed_topic", topic == null ? "" : topic);
        prompt.put("objective", before == null ? "" : before.path("keyPoint").asText(""));
        prompt.put("instruction", instruction);
        ArrayNode wanted = prompt.putArray("preferences");
        preferences.forEach(wanted::add);
        ArrayNode candidates = body.putArray("candidates");
        options.forEach(option -> candidates.add(view(option)));
        JsonNode reply = http.post().uri("/v1/reward/score").body(body).retrieve().body(JsonNode.class);
        JsonNode scores = reply == null ? null : reply.path("scores");
        if (scores == null || !scores.isArray() || scores.size() != options.size()) {
            throw new IllegalStateException("The reward model returned no score for every candidate.");
        }
        List<Double> values = new ArrayList<>();
        scores.forEach(score -> values.add(score.asDouble()));
        return values;
    }

    /**
     * The page as the reward model reads it (cf. {@code reward_view}): the title, then every slot as a
     * public element with a role from its name and a kind from its shape. Speaker notes are not shown to
     * students and are left out.
     */
    ObjectNode view(JsonNode slide) {
        ObjectNode view = json.createObjectNode();
        view.put("title", slide.path("title").asText(""));
        ArrayNode elements = view.putArray("elements");
        slide.path("slots").fields().forEachRemaining(slot -> {
            ObjectNode element = elements.addObject();
            element.put("role", role(slot.getKey()));
            JsonNode value = slot.getValue();
            element.put("kind", value.isArray() ? "bullets" : value.isObject() ? "diagram" : "text");
            element.set("content", value);
            element.put("visibility", "public");
        });
        view.putArray("notes");
        return view;
    }

    private static String role(String slot) {
        String name = slot.toLowerCase(Locale.ROOT);
        if (name.contains("example")) {
            return "example";
        }
        if (name.contains("question") || name.contains("check") || name.contains("exercise")) {
            return "prompt";
        }
        if (name.contains("term") || name.contains("glossary")) {
            return "glossary";
        }
        if (name.contains("diagram") || name.contains("figure") || name.contains("visual")) {
            return "diagram";
        }
        return "rule";
    }
}
