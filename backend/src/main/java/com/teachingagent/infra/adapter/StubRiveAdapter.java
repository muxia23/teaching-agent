package com.teachingagent.infra.adapter;

import org.springframework.stereotype.Component;

@Component
public class StubRiveAdapter implements RiveAdapter {
    @Override
    public String normalizeUrl(String accessUrl) {
        return accessUrl + (accessUrl.contains("?") ? "&" : "?") + "provider=rive";
    }
}
