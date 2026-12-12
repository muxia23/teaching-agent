package com.teachingagent.infra.adapter;

import java.util.List;

public interface FunAsrAdapter {

    List<AsrSegment> transcribeWithSegments(byte[] audioBytes, AsrOptions options);

    default List<AsrSegment> transcribeWithSegments(byte[] audioBytes, String sourceReference, AsrOptions options) {
        return transcribeWithSegments(audioBytes, options);
    }

    default String transcribe(byte[] bytes) {
        return transcribeWithSegments(bytes, AsrOptions.defaults()).stream()
                .map(AsrSegment::text)
                .filter(text -> text != null && !text.isBlank())
                .reduce((left, right) -> left + "\n" + right)
                .orElse("");
    }

    default String provider() {
        return "stub";
    }

    record AsrSegment(
            String text,
            long startMs,
            long endMs,
            double confidence,
            boolean isFinal
    ) {
    }

    record AsrOptions(
            String language,
            boolean enableTimestamp,
            boolean enablePunctuation
    ) {
        public static AsrOptions defaults() {
            return new AsrOptions("zh", true, true);
        }
    }
}
