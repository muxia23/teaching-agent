package com.teachingagent.infra.adapter;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.util.List;

@Component
@ConditionalOnProperty(name = "app.providers.parse-engine", havingValue = "stub", matchIfMissing = true)
public class StubFfmpegAdapter implements FfmpegAdapter {

    @Override
    public VideoPreprocessResult preprocess(VideoSource videoSource) {
        String baseName = videoSource == null || videoSource.fileName() == null || videoSource.fileName().isBlank()
                ? "video"
                : videoSource.fileName().replaceAll("\\.[^.]+$", "");
        return new VideoPreprocessResult(
                3,
                new ExtractedAudio(baseName + ".wav", "audio/wav", "stub-audio".getBytes(StandardCharsets.UTF_8)),
                List.of(
                        new ExtractedFrame(1, "frame-001.png", "image/png", "stub-frame-1".getBytes(StandardCharsets.UTF_8)),
                        new ExtractedFrame(2, "frame-002.png", "image/png", "stub-frame-2".getBytes(StandardCharsets.UTF_8))
                )
        );
    }

    @Override
    public String provider() {
        return "stub-ffmpeg";
    }
}
