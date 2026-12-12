package com.teachingagent.infra.adapter;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Component
@ConditionalOnExpression(
        "'${app.providers.parse-engine:stub}' == 'router' " +
                "or '${app.providers.parse-engine:stub}' == 'hybrid'"
)
public class SystemFfmpegAdapter implements FfmpegAdapter {

    private static final Logger log = LoggerFactory.getLogger(SystemFfmpegAdapter.class);
    private static final Pattern DURATION_PATTERN = Pattern.compile("Duration:\\s*(\\d+):(\\d+):(\\d+)(?:\\.(\\d+))?");

    private final String ffmpegCommand;
    private final int frameIntervalSeconds;
    private final Duration timeout;

    public SystemFfmpegAdapter(
            @Value("${app.ffmpeg.command:ffmpeg}") String ffmpegCommand,
            @Value("${app.ffmpeg.frame-interval-seconds:5}") int frameIntervalSeconds,
            @Value("${app.ffmpeg.timeout:120s}") Duration timeout) {
        this.ffmpegCommand = ffmpegCommand;
        this.frameIntervalSeconds = frameIntervalSeconds;
        this.timeout = timeout;
    }

    @Override
    public VideoPreprocessResult preprocess(VideoSource videoSource) {
        if (videoSource == null || videoSource.bytes() == null || videoSource.bytes().length == 0) {
            throw new IllegalArgumentException("FFmpeg video bytes are empty");
        }
        if (ffmpegCommand == null || ffmpegCommand.isBlank()) {
            throw new IllegalStateException("FFMPEG_COMMAND is blank. Configure app.ffmpeg.command or environment variable FFMPEG_COMMAND.");
        }
        if (frameIntervalSeconds < 1) {
            throw new IllegalStateException("FFmpeg frame interval must be greater than 0 seconds");
        }

        Path tempDir = null;
        try {
            tempDir = Files.createTempDirectory("teaching-agent-ffmpeg-");
            Path inputPath = tempDir.resolve("input" + safeExtension(videoSource.fileName()));
            Files.write(inputPath, videoSource.bytes());

            Path audioPath = tempDir.resolve("audio.wav");
            CommandResult audioCommand = runAudioExtract(inputPath, audioPath);
            Integer durationSeconds = parseDurationSeconds(audioCommand.stderr());
            if (!Files.exists(audioPath) || Files.size(audioPath) <= 0) {
                throw new IllegalStateException("FFmpeg audio extraction completed but output file was not generated");
            }

            Path framesDir = tempDir.resolve("frames");
            Files.createDirectories(framesDir);
            String outputPattern = framesDir.resolve("frame-%03d.png").toString();
            CommandResult frameCommand = runFrameExtract(inputPath, outputPattern);
            if (durationSeconds == null) {
                durationSeconds = parseDurationSeconds(frameCommand.stderr());
            }

            List<Path> framePaths = listFrameFiles(framesDir);
            if (framePaths.isEmpty()) {
                throw new IllegalStateException("FFmpeg key frame extraction completed but no frame files were generated");
            }

            List<ExtractedFrame> frames = new ArrayList<>();
            for (int i = 0; i < framePaths.size(); i++) {
                Path framePath = framePaths.get(i);
                frames.add(new ExtractedFrame(
                        i + 1,
                        framePath.getFileName().toString(),
                        "image/png",
                        Files.readAllBytes(framePath)
                ));
            }

            return new VideoPreprocessResult(
                    durationSeconds,
                    new ExtractedAudio("audio.wav", "audio/wav", Files.readAllBytes(audioPath)),
                    frames
            );
        } catch (IOException ex) {
            throw new IllegalStateException("FFmpeg preprocessing failed due to local file I/O error: " + summarizeFailure(ex.getMessage()), ex);
        } finally {
            if (tempDir != null) {
                deleteRecursively(tempDir);
            }
        }
    }

    @Override
    public String provider() {
        return "system-ffmpeg";
    }

    private CommandResult runAudioExtract(Path inputPath, Path audioPath) throws IOException {
        return execute(List.of(
                ffmpegCommand,
                "-hide_banner",
                "-y",
                "-i",
                inputPath.toString(),
                "-vn",
                "-acodec",
                "pcm_s16le",
                "-ac",
                "1",
                "-ar",
                "16000",
                audioPath.toString()
        ), "audio extraction");
    }

    private CommandResult runFrameExtract(Path inputPath, String outputPattern) throws IOException {
        return execute(List.of(
                ffmpegCommand,
                "-hide_banner",
                "-y",
                "-i",
                inputPath.toString(),
                "-vf",
                "fps=1/" + frameIntervalSeconds,
                outputPattern
        ), "key frame extraction");
    }

    private CommandResult execute(List<String> command, String action) throws IOException {
        ProcessBuilder processBuilder = new ProcessBuilder(command);
        long startedAt = System.nanoTime();
        try {
            Process process = processBuilder.start();
            boolean finished = process.waitFor(timeout.toSeconds(), TimeUnit.SECONDS);
            if (!finished) {
                process.destroyForcibly();
                throw new IllegalStateException("FFmpeg " + action + " timed out after " + timeout.toSeconds() + "s");
            }
            String stdout = new String(process.getInputStream().readAllBytes());
            String stderr = new String(process.getErrorStream().readAllBytes());
            long elapsedMs = Duration.ofNanos(System.nanoTime() - startedAt).toMillis();
            log.debug("FFmpeg {} completed in {} ms with exitCode={}", action, elapsedMs, process.exitValue());
            if (process.exitValue() != 0) {
                throw new IllegalStateException("FFmpeg " + action + " failed with exit code "
                        + process.exitValue() + ": " + summarizeFailure(stderr.isBlank() ? stdout : stderr));
            }
            return new CommandResult(stdout, stderr);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("FFmpeg " + action + " execution was interrupted", ex);
        } catch (IOException ex) {
            throw new IllegalStateException(buildStartFailureMessage(ex), ex);
        }
    }

    private String buildStartFailureMessage(IOException ex) {
        String message = ex.getMessage() == null ? "" : ex.getMessage().toLowerCase(Locale.ROOT);
        if (message.contains("no such file") || message.contains("cannot run program")) {
            return "FFmpeg command '" + ffmpegCommand + "' was not found. Configure app.ffmpeg.command or FFMPEG_COMMAND.";
        }
        return "Failed to start FFmpeg command '" + ffmpegCommand + "': " + summarizeFailure(ex.getMessage());
    }

    private Integer parseDurationSeconds(String stderr) {
        if (stderr == null || stderr.isBlank()) {
            return null;
        }
        Matcher matcher = DURATION_PATTERN.matcher(stderr);
        if (!matcher.find()) {
            return null;
        }
        int hours = Integer.parseInt(matcher.group(1));
        int minutes = Integer.parseInt(matcher.group(2));
        int seconds = Integer.parseInt(matcher.group(3));
        return (hours * 3600) + (minutes * 60) + seconds;
    }

    private List<Path> listFrameFiles(Path framesDir) throws IOException {
        List<Path> framePaths = new ArrayList<>();
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(framesDir, "*.png")) {
            for (Path path : stream) {
                framePaths.add(path);
            }
        }
        framePaths.sort(Comparator.comparing(path -> path.getFileName().toString()));
        return framePaths;
    }

    private String safeExtension(String fileName) {
        if (fileName == null || fileName.isBlank()) {
            return ".mp4";
        }
        int dotIndex = fileName.lastIndexOf('.');
        if (dotIndex < 0 || dotIndex == fileName.length() - 1) {
            return ".mp4";
        }
        String extension = fileName.substring(dotIndex);
        return extension.length() > 10 ? ".mp4" : extension;
    }

    private String summarizeFailure(String message) {
        if (message == null || message.isBlank()) {
            return "unknown ffmpeg error";
        }
        String normalized = message.replaceAll("\\s+", " ").trim();
        return normalized.length() <= 240 ? normalized : normalized.substring(0, 240);
    }

    private void deleteRecursively(Path root) {
        try (var walk = Files.walk(root)) {
            walk.sorted(Comparator.reverseOrder()).forEach(path -> {
                try {
                    Files.deleteIfExists(path);
                } catch (IOException ignored) {
                }
            });
        } catch (IOException ignored) {
        }
    }

    private record CommandResult(String stdout, String stderr) {
    }
}
