package com.teachingagent.infra.adapter;

import org.springframework.stereotype.Component;

@Component
public class StubPoiAdapter implements PoiAdapter {
    @Override
    public String parseOffice(byte[] bytes) {
        return "stub-office-content";
    }
}
