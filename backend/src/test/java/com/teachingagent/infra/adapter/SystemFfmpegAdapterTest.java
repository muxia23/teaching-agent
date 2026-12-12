package com.teachingagent.infra.adapter;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SystemFfmpegAdapterTest {

    @TempDir
    Path tempDir;

    @Test
    void shouldExtractAudioAndKeyFrames() throws Exception {
        Path script = createScript("fake-ffmpeg-success.sh", """
                #!/bin/sh
                last=""
                for arg in "$@"; do
                  last="$arg"
                done
                echo "Duration: 00:00:12.34, start: 0.000000, bitrate: 800 kb/s" >&2
                case "$last" in
                  *.wav)
                    mkdir -p "$(dirname "$last")"
                    printf "audio-bytes" > "$last"
                    ;;
                  *%03d.png)
                    dir=$(dirname "$last")
                    mkdir -p "$dir"
                    printf "frame-1" > "$dir/frame-001.png"
                    printf "frame-2" > "$dir/frame-002.png"
                    ;;
                  *)
                    echo "unexpected output: $last" >&2
                    exit 9
                    ;;
                esac
                exit 0
                """);
        SystemFfmpegAdapter adapter = new SystemFfmpegAdapter(script.toString(), 5, Duration.ofSeconds(10));

        FfmpegAdapter.VideoPreprocessResult result = adapter.preprocess(new FfmpegAdapter.VideoSource(
                "video-bytes".getBytes(StandardCharsets.UTF_8),
                "lesson.mp4",
                "video/mp4"
        ));

        assertThat(result.durationSeconds()).isEqualTo(12);
        assertThat(result.audio()).isNotNull();
        assertThat(result.audio().mimeType()).isEqualTo("audio/wav");
        assertThat(new String(result.audio().bytes(), StandardCharsets.UTF_8)).isEqualTo("audio-bytes");
        assertThat(result.keyFrames()).hasSize(2);
        assertThat(result.keyFrames()).extracting(FfmpegAdapter.ExtractedFrame::frameIndex).containsExactly(1, 2);
        assertThat(new String(result.keyFrames().get(0).bytes(), StandardCharsets.UTF_8)).isEqualTo("frame-1");
        assertThat(new String(result.keyFrames().get(1).bytes(), StandardCharsets.UTF_8)).isEqualTo("frame-2");
    }

    @Test
    void shouldReportMissingFfmpegCommandClearly() {
        SystemFfmpegAdapter adapter = new SystemFfmpegAdapter(
                tempDir.resolve("missing-ffmpeg").toString(),
                5,
                Duration.ofSeconds(5)
        );

        assertThatThrownBy(() -> adapter.preprocess(new FfmpegAdapter.VideoSource(
                "video-bytes".getBytes(StandardCharsets.UTF_8),
                "lesson.mp4",
                "video/mp4"
        ))).isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("was not found")
                .hasMessageContaining("FFMPEG_COMMAND");
    }

    @Test
    void shouldReportCommandFailureClearly() throws Exception {
        Path script = createScript("fake-ffmpeg-fail.sh", """
                #!/bin/sh
                echo "encoder init failed" >&2
                exit 3
                """);
        SystemFfmpegAdapter adapter = new SystemFfmpegAdapter(script.toString(), 5, Duration.ofSeconds(5));

        assertThatThrownBy(() -> adapter.preprocess(new FfmpegAdapter.VideoSource(
                "video-bytes".getBytes(StandardCharsets.UTF_8),
                "lesson.mp4",
                "video/mp4"
        ))).isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("audio extraction failed with exit code 3")
                .hasMessageContaining("encoder init failed");
    }

    @Test
    void shouldReportMissingOutputFileClearly() throws Exception {
        Path script = createScript("fake-ffmpeg-no-output.sh", """
                #!/bin/sh
                echo "Duration: 00:00:02.00" >&2
                exit 0
                """);
        SystemFfmpegAdapter adapter = new SystemFfmpegAdapter(script.toString(), 5, Duration.ofSeconds(5));

        assertThatThrownBy(() -> adapter.preprocess(new FfmpegAdapter.VideoSource(
                "video-bytes".getBytes(StandardCharsets.UTF_8),
                "lesson.mp4",
                "video/mp4"
        ))).isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("output file was not generated");
    }

    private Path createScript(String fileName, String content) throws Exception {
        Path script = tempDir.resolve(fileName);
        Files.writeString(script, content, StandardCharsets.UTF_8);
        boolean executable = script.toFile().setExecutable(true);
        assertThat(executable).isTrue();
        return script;
    }
}
