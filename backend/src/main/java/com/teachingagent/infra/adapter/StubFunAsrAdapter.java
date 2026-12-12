package com.teachingagent.infra.adapter;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
@ConditionalOnProperty(name = "app.asr.provider", havingValue = "stub", matchIfMissing = true)
public class StubFunAsrAdapter implements FunAsrAdapter {
    @Override
    public List<AsrSegment> transcribeWithSegments(byte[] audioBytes, AsrOptions options) {
        return List.of(new AsrSegment("stub-transcript", 0L, 2000L, 0.99, true));
    }

    @Override
    public String provider() {
        return "stub";
    }
}
