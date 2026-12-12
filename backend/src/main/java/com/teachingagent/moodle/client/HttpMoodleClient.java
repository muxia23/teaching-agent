package com.teachingagent.moodle.client;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.teachingagent.common.error.ErrorCode;
import com.teachingagent.common.exception.AppException;

import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;

public class HttpMoodleClient implements MoodleClient {

    private final String baseUrl;
    private final String publicUrl;
    private final String token;
    private final int readTimeoutMs;
    private final HttpClient httpClient;
    private final ObjectMapper objectMapper;

    public HttpMoodleClient(String baseUrl, String publicUrl, String token, int connectTimeoutMs, int readTimeoutMs) {
        this(baseUrl, publicUrl, token, readTimeoutMs, HttpClient.newBuilder()
                .connectTimeout(Duration.ofMillis(connectTimeoutMs))
                .followRedirects(HttpClient.Redirect.NORMAL)
                .build(), new ObjectMapper());
    }

    HttpMoodleClient(String baseUrl, String publicUrl, String token, int readTimeoutMs,
                     HttpClient httpClient, ObjectMapper objectMapper) {
        this.baseUrl = stripTrailingSlash(baseUrl);
        this.publicUrl = stripTrailingSlash(publicUrl);
        this.token = token;
        this.readTimeoutMs = readTimeoutMs;
        this.httpClient = httpClient;
        this.objectMapper = objectMapper;
    }

    @Override
    public boolean configured() {
        return true;
    }

    @Override
    public MoodleCourse ensureCourse(String idNumber, String fullName) {
        JsonNode existing = call("core_course_get_courses_by_field", Map.of(
                "field", "idnumber",
                "value", idNumber
        ));
        JsonNode courses = existing.path("courses");
        if (courses.isArray() && !courses.isEmpty()) {
            long id = courses.get(0).path("id").asLong();
            return new MoodleCourse(id, courseUrl(id));
        }
        String shortName = shortName(idNumber);
        JsonNode created = call("core_course_create_courses", Map.of(
                "courses[0][fullname]", truncate(fullName == null || fullName.isBlank() ? "Lesson" : fullName.trim(), 254),
                "courses[0][shortname]", shortName,
                "courses[0][categoryid]", "1",
                "courses[0][idnumber]", idNumber,
                "courses[0][visible]", "1",
                "courses[0][format]", "topics"
        ));
        JsonNode first = created.isArray() ? created.path(0) : created;
        long id = first.path("id").asLong();
        if (id <= 0) {
            throw moodleFailure("Moodle did not return a course id.");
        }
        return new MoodleCourse(id, courseUrl(id));
    }

    @Override
    public int uploadDraft(String fileName, byte[] content) {
        String boundary = "----teaching-agent-" + Integer.toHexString(fileName.hashCode()) + Integer.toHexString(content.length);
        byte[] body = multipart(boundary, fileName, content);
        HttpRequest request = HttpRequest.newBuilder(URI.create(baseUrl + "/webservice/upload.php?token=" + encode(token) + "&filearea=draft"))
                .timeout(Duration.ofMillis(readTimeoutMs))
                .header("Content-Type", "multipart/form-data; boundary=" + boundary)
                .POST(HttpRequest.BodyPublishers.ofByteArray(body))
                .build();
        JsonNode uploaded = send(request);
        JsonNode first = uploaded.isArray() ? uploaded.path(0) : uploaded;
        int itemId = first.path("itemid").asInt();
        if (itemId <= 0) {
            throw moodleFailure("Moodle did not accept the file.");
        }
        return itemId;
    }

    @Override
    public MoodleResource publishFile(long courseId, int section, String sectionName, String name, String key,
                                      int draftItemId) {
        Map<String, String> fields = new LinkedHashMap<>();
        fields.put("courseid", Long.toString(courseId));
        fields.put("section", Integer.toString(section));
        fields.put("sectionname", sectionName == null ? "" : sectionName);
        fields.put("name", name);
        fields.put("idnumber", key);
        fields.put("draftitemid", Integer.toString(draftItemId));
        JsonNode published = call("local_teachingagent_publish_week_file", fields);
        long moduleId = published.path("cmid").asLong();
        if (moduleId <= 0) {
            throw moodleFailure("Moodle did not add the file to the course.");
        }
        return new MoodleResource(moduleId, published.path("name").asText(name), published.path("replaced").asBoolean(false));
    }

    @Override
    public void nameSections(long courseId, java.util.SortedMap<Integer, String> names) {
        Map<String, String> fields = new LinkedHashMap<>();
        fields.put("courseid", Long.toString(courseId));
        int i = 0;
        for (Map.Entry<Integer, String> entry : names.entrySet()) {
            fields.put("sections[" + i + "][section]", Integer.toString(entry.getKey()));
            fields.put("sections[" + i + "][name]", entry.getValue());
            i++;
        }
        call("local_teachingagent_name_sections", fields);
    }

    private JsonNode call(String function, Map<String, String> fields) {
        Map<String, String> form = new LinkedHashMap<>();
        form.put("wstoken", token);
        form.put("wsfunction", function);
        form.put("moodlewsrestformat", "json");
        form.putAll(fields);
        HttpRequest request = HttpRequest.newBuilder(URI.create(baseUrl + "/webservice/rest/server.php"))
                .timeout(Duration.ofMillis(readTimeoutMs))
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(encodeForm(form)))
                .build();
        return send(request);
    }

    private JsonNode send(HttpRequest request) {
        HttpResponse<String> response;
        try {
            response = httpClient.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        } catch (Exception ex) {
            throw moodleFailure("Moodle did not respond.");
        }
        String body = response.body() == null ? "" : response.body();
        if (response.statusCode() < 200 || response.statusCode() >= 300) {
            throw moodleFailure("Moodle returned status " + response.statusCode() + ".");
        }
        JsonNode node;
        try {
            node = objectMapper.readTree(body);
        } catch (Exception ex) {
            throw moodleFailure("Moodle returned a response that could not be read.");
        }
        if (node.hasNonNull("exception")) {
            String message = node.path("message").asText("Moodle rejected the request.");
            throw moodleFailure(message);
        }
        if (node.isArray() && !node.isEmpty() && node.get(0).hasNonNull("exception")) {
            throw moodleFailure(node.get(0).path("message").asText("Moodle rejected the file."));
        }
        return node;
    }

    private byte[] multipart(String boundary, String fileName, byte[] content) {
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            String safeName = fileName.replace("\"", "");
            String header = "--" + boundary + "\r\n"
                    + "Content-Disposition: form-data; name=\"file_1\"; filename=\"" + safeName + "\"\r\n"
                    + "Content-Type: application/octet-stream\r\n\r\n";
            out.write(header.getBytes(StandardCharsets.UTF_8));
            out.write(content);
            out.write(("\r\n--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8));
            return out.toByteArray();
        } catch (Exception ex) {
            throw moodleFailure("The export file could not be prepared.");
        }
    }

    private String encodeForm(Map<String, String> fields) {
        StringBuilder body = new StringBuilder();
        for (Map.Entry<String, String> field : fields.entrySet()) {
            if (!body.isEmpty()) {
                body.append('&');
            }
            body.append(encode(field.getKey())).append('=').append(encode(field.getValue()));
        }
        return body.toString();
    }

    private String courseUrl(long id) {
        return publicUrl + "/course/view.php?id=" + id;
    }

    private String shortName(String idNumber) {
        String value = "ta_" + (idNumber == null ? "lesson" : idNumber.trim());
        return truncate(value, 100);
    }

    private String truncate(String value, int max) {
        if (value.length() <= max) {
            return value;
        }
        return value.substring(0, max);
    }

    private String encode(String value) {
        return URLEncoder.encode(value == null ? "" : value, StandardCharsets.UTF_8);
    }

    private AppException moodleFailure(String message) {
        String text = message == null ? "Moodle did not accept the publication." : message;
        if (token != null && !token.isBlank()) {
            text = text.replace(token, "[redacted]");
        }
        text = text.replaceAll("\\s+", " ").trim();
        if (text.length() > 300) {
            text = text.substring(0, 300);
        }
        return new AppException(ErrorCode.SERVICE_UNAVAILABLE, text);
    }

    private static String stripTrailingSlash(String value) {
        String text = value == null ? "" : value.trim();
        while (text.endsWith("/")) {
            text = text.substring(0, text.length() - 1);
        }
        return text;
    }
}
