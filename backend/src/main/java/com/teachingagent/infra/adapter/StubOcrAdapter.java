package com.teachingagent.infra.adapter;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
@ConditionalOnProperty(name = "app.providers.parse-engine", havingValue = "stub")
public class StubOcrAdapter implements OcrAdapter {

    @Override
    public OcrResult recognize(byte[] bytes, String fileName) {
        OcrBlock block = new OcrBlock(
                1,
                "stub-ocr-content",
                new BoundingBox(0, 0, 120, 24),
                List.of(
                        new Point(0, 0),
                        new Point(120, 0),
                        new Point(120, 24),
                        new Point(0, 24)
                ),
                1.0
        );
        return new OcrResult(block.text(), List.of(block));
    }
}
