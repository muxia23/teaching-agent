package com.teachingagent.infra.adapter;

import java.io.InputStream;

public interface TikaAdapter {
    String detectMimeType(byte[] bytes, String fileName);

    ParseResult parse(InputStream inputStream, String mimeType);

    record ParseResult(String text, String mimeType) {
    }
}
