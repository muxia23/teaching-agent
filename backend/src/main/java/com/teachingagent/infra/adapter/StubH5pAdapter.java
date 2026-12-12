package com.teachingagent.infra.adapter;

import org.springframework.stereotype.Component;

@Component
public class StubH5pAdapter implements H5pAdapter {
    @Override
    public String normalizeUrl(String accessUrl) {
        return accessUrl + (accessUrl.contains("?") ? "&" : "?") + "provider=h5p";
    }
}
