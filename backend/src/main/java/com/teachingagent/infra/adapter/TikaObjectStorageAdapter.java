package com.teachingagent.infra.adapter;

import org.apache.tika.Tika;
import org.apache.tika.exception.TikaException;
import org.apache.tika.metadata.Metadata;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.InputStream;

@Component
@ConditionalOnExpression(
        "'${app.providers.parse-engine:stub}' == 'tika' " +
                "or '${app.providers.parse-engine:stub}' == 'ocr' " +
                "or '${app.providers.parse-engine:stub}' == 'router' " +
                "or '${app.providers.parse-engine:stub}' == 'hybrid'"
)
public class TikaObjectStorageAdapter implements TikaAdapter {

    private final Tika tika = new Tika();

    @Override
    public String detectMimeType(byte[] bytes, String fileName) {
        try {
            return tika.detect(bytes, fileName);
        } catch (Exception ex) {
            return "application/octet-stream";
        }
    }

    @Override
    public ParseResult parse(InputStream inputStream, String mimeType) {
        Metadata metadata = new Metadata();
        if (mimeType != null && !mimeType.isBlank()) {
            metadata.set(Metadata.CONTENT_TYPE, mimeType);
        }
        try {
            String text = tika.parseToString(inputStream, metadata);
            String resolvedMimeType = metadata.get(Metadata.CONTENT_TYPE);
            if (resolvedMimeType == null || resolvedMimeType.isBlank()) {
                resolvedMimeType = mimeType == null || mimeType.isBlank() ? "application/octet-stream" : mimeType;
            }
            return new ParseResult(text, resolvedMimeType);
        } catch (IOException | TikaException ex) {
            throw new IllegalStateException("Tika parse failed", ex);
        }
    }
}
