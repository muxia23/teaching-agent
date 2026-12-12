package com.teachingagent.infra.adapter;

import java.util.List;

public interface FfmpegAdapter {

    VideoPreprocessResult preprocess(VideoSource videoSource);

    default String provider() {
        return "ffmpeg";
    }

    record VideoSource(byte[] bytes, String fileName, String mimeType) {
    }

    record VideoPreprocessResult(Integer durationSeconds,
                                 ExtractedAudio audio,
                                 List<ExtractedFrame> keyFrames) {
        public VideoPreprocessResult {
            keyFrames = keyFrames == null ? List.of() : List.copyOf(keyFrames);
        }
    }

    record ExtractedAudio(String fileName, String mimeType, byte[] bytes) {
    }

    record ExtractedFrame(int frameIndex, String fileName, String mimeType, byte[] bytes) {
    }
}
