package com.teachingagent.ai.provider;

public record AiProviderHealth(
        String status,
        boolean configured,
        boolean ready,
        String endpoint,
        Integer httpStatus,
        String detail
) {
}
