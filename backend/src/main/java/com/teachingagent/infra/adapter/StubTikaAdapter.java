package com.teachingagent.infra.adapter;

import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.stereotype.Component;

import java.io.InputStream;

@Component
@ConditionalOnExpression(
        "'${app.providers.parse-engine:stub}' == 'stub' or '${app.providers.parse-engine:stub}' == 'poi'"
)
public class StubTikaAdapter implements TikaAdapter {
    @Override
    public String detectMimeType(byte[] bytes, String fileName) {
        if (fileName != null && fileName.endsWith(".pdf")) {
            return "application/pdf";
        }
        if (fileName != null && fileName.endsWith(".docx")) {
            return "application/vnd.openxmlformats-officedocument.wordprocessingml.document";
        }
        if (fileName != null && fileName.endsWith(".pptx")) {
            return "application/vnd.openxmlformats-officedocument.presentationml.presentation";
        }
        return "application/octet-stream";
    }

    @Override
    public ParseResult parse(InputStream inputStream, String mimeType) {
        String resolvedMimeType = mimeType == null || mimeType.isBlank() ? "application/octet-stream" : mimeType;
        return new ParseResult("", resolvedMimeType);
    }
}
