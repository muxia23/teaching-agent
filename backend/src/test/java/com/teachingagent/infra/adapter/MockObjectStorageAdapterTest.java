package com.teachingagent.infra.adapter;

import com.teachingagent.infra.time.TimeProvider;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class MockObjectStorageAdapterTest {

    @TempDir
    Path directory;

    @Test
    void shouldReadBytesBackFromANewInstance() {
        byte[] bytes = "<p>Dijkstra</p>".getBytes(StandardCharsets.UTF_8);
        var first = adapter(directory);
        var stored = first.upload("lesson/plan.html", bytes, "text/html");

        var second = adapter(directory);

        assertThat(second.readObject(stored.storagePath())).isEqualTo(bytes);
        assertThat(second.contentTypeOf(stored.storagePath())).isEqualTo("text/html");
        assertThat(second.head(stored.storagePath()).contentLength()).isEqualTo(bytes.length);
    }

    @Test
    void shouldStayInMemoryWhenDirIsBlank() {
        byte[] bytes = "hi".getBytes(StandardCharsets.UTF_8);
        var first = new MockObjectStorageAdapter(new TimeProvider(), "/api/v1", "   ");
        var stored = first.upload("lesson/plan.html", bytes, "text/html");

        var second = new MockObjectStorageAdapter(new TimeProvider(), "/api/v1", "");

        assertThat(first.readObject(stored.storagePath())).isEqualTo(bytes);
        assertThat(second.readObject(stored.storagePath())).isEmpty();
        assertThat(second.contentTypeOf(stored.storagePath())).isEqualTo("application/octet-stream");
    }

    @Test
    void shouldDropParentSegments() throws Exception {
        Path outside = Files.createTempFile("teaching-agent-outside", ".txt");
        Files.writeString(outside, "secret");
        try {
            var adapter = adapter(directory);
            var stored = adapter.upload("../" + outside.getFileName(), "inside".getBytes(StandardCharsets.UTF_8), "text/plain");

            assertThat(Files.readString(outside)).isEqualTo("secret");
            assertThat(adapter.readObject(outside.toString())).isEmpty();
            assertThat(adapter.readObject(stored.storagePath())).isEqualTo("inside".getBytes(StandardCharsets.UTF_8));
            try (var walk = Files.walk(directory)) {
                assertThat(walk.filter(Files::isRegularFile))
                        .allSatisfy(path -> assertThat(path.startsWith(directory)).isTrue());
            }
        } finally {
            Files.deleteIfExists(outside);
        }
    }

    private static MockObjectStorageAdapter adapter(Path root) {
        return new MockObjectStorageAdapter(new TimeProvider(), "/api/v1", root.toString());
    }
}
