package com.teachingagent.infra.health;

import java.util.List;

public record SystemCapabilitiesVO(
        List<String> activeProfiles,
        boolean demoMode,
        ProviderModesVO providers,
        PptEnvironmentVO ppt
) {
}
