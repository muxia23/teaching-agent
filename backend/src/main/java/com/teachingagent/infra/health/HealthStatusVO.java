package com.teachingagent.infra.health;

import java.time.OffsetDateTime;

public record HealthStatusVO(String service, String status, OffsetDateTime checkedAt, HealthDependenciesVO dependencies) {
}
