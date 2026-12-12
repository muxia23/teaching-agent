package com.teachingagent.moodle.client;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.teachingagent.moodle.MoodleClientConfiguration;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;

import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

class HttpMoodleClientTest {

    @Test
    void shouldCreateACourseAndUploadAFile() throws Exception {
        List<String> calls = new ArrayList<>();
        AtomicReference<String> uploadBody = new AtomicReference<>();
        HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/", exchange -> {
            String path = exchange.getRequestURI().getPath();
            String request = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            calls.add(path + " " + request);
            if (path.endsWith("/upload.php")) {
                uploadBody.set(request);
            }
            byte[] response = responseFor(path, request).getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, response.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(response);
            }
        });
        server.start();
        try {
            int port = server.getAddress().getPort();
            HttpMoodleClient client = new HttpMoodleClient(
                    "http://127.0.0.1:" + port,
                    "https://omega.example:8445",
                    "test-token",
                    5000,
                    HttpClient.newHttpClient(),
                    new ObjectMapper()
            );

            MoodleCourse course = client.ensureCourse("proj_demo", "Hash tables");
            int draftId = client.uploadDraft("Hash_tables_lesson_plan.html", "<p>Hash</p>".getBytes(StandardCharsets.UTF_8));
            MoodleResource resource = client.publishFile(course.id(), 9, "Week 9 · Hash tables",
                    "Week 9 · Hash tables · Slides", "ta-proj_demo", draftId);
            client.nameSections(course.id(), new java.util.TreeMap<>(java.util.Map.of(1, "Week 1 · Big-O", 2, "Week 2 · Arrays")));

            assertThat(course.id()).isEqualTo(8);
            assertThat(course.url()).isEqualTo("https://omega.example:8445/course/view.php?id=8");
            assertThat(draftId).isEqualTo(55);
            assertThat(resource.courseModuleId()).isEqualTo(9);
            assertThat(resource.replaced()).isTrue();
            assertThat(calls.get(0)).contains("core_course_get_courses_by_field");
            assertThat(calls.get(0)).contains("proj_demo");
            assertThat(calls.get(1)).contains("core_course_create_courses");
            assertThat(calls.get(1)).contains("Hash+tables");
            assertThat(uploadBody.get()).contains("Hash_tables_lesson_plan.html");
            assertThat(calls.get(3)).contains("local_teachingagent_publish_week_file");
            assertThat(calls.get(3)).contains("section=9");
            assertThat(calls.get(3)).contains("idnumber=ta-proj_demo");
            assertThat(calls.get(3)).contains("draftitemid=55");
            assertThat(calls.get(4)).contains("local_teachingagent_name_sections");
            assertThat(calls.get(4)).contains("courseid=8");
            assertThat(calls.get(4)).contains("sections%5B0%5D%5Bsection%5D=1");
            assertThat(calls.get(4)).contains("sections%5B1%5D%5Bname%5D=Week+2+%C2%B7+Arrays");
            assertThat(String.join("\n", calls)).doesNotContain("test-token=");
        } finally {
            server.stop(0);
        }
    }

    @Test
    void shouldLeaveTheClientUnconfiguredWhenTheTokenIsBlank() {
        MoodleClient client = MoodleClientConfiguration.create("https://moodle.example", "https://moodle.example", "  ", 1000, 1000);
        assertThat(client).isInstanceOf(UnconfiguredMoodleClient.class);
        assertThat(client.configured()).isFalse();
    }

    private String responseFor(String path, String request) {
        if (path.endsWith("/upload.php")) {
            return "[{\"itemid\":55,\"filename\":\"Hash_tables_lesson_plan.html\"}]";
        }
        if (request.contains("core_course_get_courses_by_field")) {
            return "{\"courses\":[]}";
        }
        if (request.contains("core_course_create_courses")) {
            return "[{\"id\":8,\"shortname\":\"ta_proj_demo\"}]";
        }
        if (request.contains("local_teachingagent_publish_week_file")) {
            return "{\"cmid\":9,\"name\":\"Week 9 · Hash tables · Slides\",\"replaced\":true}";
        }
        if (request.contains("local_teachingagent_name_sections")) {
            return "{\"renamed\":2}";
        }
        return "{\"exception\":\"moodle_exception\",\"message\":\"unexpected\"}";
    }
}
