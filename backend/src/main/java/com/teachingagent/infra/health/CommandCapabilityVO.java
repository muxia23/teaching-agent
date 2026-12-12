package com.teachingagent.infra.health;

public record CommandCapabilityVO(boolean available, String command, String resolvedPath) {
}
