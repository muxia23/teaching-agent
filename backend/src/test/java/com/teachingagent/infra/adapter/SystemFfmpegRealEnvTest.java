package com.teachingagent.infra.adapter;

import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;

class SystemFfmpegRealEnvTest {

    @TempDir
    Path tempDir;

    @Test
    void shouldRunAgainstRealFfmpegBinaryWhenAvailable() throws Exception {
        Assumptions.assumeTrue(isExecutableOnPath("ffmpeg"), "ffmpeg is not available on PATH");

        Path inputVideo = tempDir.resolve("sample.mp4");
        Process process = new ProcessBuilder(
                "ffmpeg",
                "-hide_banner",
                "-y",
                "-f", "lavfi",
                "-i", "color=c=black:s=320x240:d=1",
                "-f", "lavfi",
                "-i", "sine=frequency=880:duration=1",
                "-shortest",
                "-c:v", "libx264",
                "-pix_fmt", "yuv420p",
                "-c:a", "aac",
                inputVideo.toString()
        ).start();
        int exitCode = process.waitFor();
        assertThat(exitCode).isEqualTo(0);

        SystemFfmpegAdapter adapter = new SystemFfmpegAdapter("ffmpeg", 1, Duration.ofSeconds(30));
        FfmpegAdapter.VideoPreprocessResult result = adapter.preprocess(new FfmpegAdapter.VideoSource(
                Files.readAllBytes(inputVideo),
                "sample.mp4",
                "video/mp4"
        ));

        assertThat(result.durationSeconds()).isNotNull();
        assertThat(result.audio()).isNotNull();
        assertThat(result.audio().bytes()).isNotEmpty();
        assertThat(result.keyFrames()).isNotEmpty();
        assertThat(result.keyFrames().get(0).bytes()).isNotEmpty();
    }

    private boolean isExecutableOnPath(String command) {
        String pathValue = System.getenv("PATH");
        if (pathValue == null || pathValue.isBlank()) {
            return false;
        }
        for (String entry : pathValue.split(java.io.File.pathSeparator)) {
            if (entry == null || entry.isBlank()) {
                continue;
            }
            Path candidate = Path.of(entry, command);
            if (Files.isRegularFile(candidate) && Files.isExecutable(candidate)) {
                return true;
            }
        }
        return false;
    }
}
