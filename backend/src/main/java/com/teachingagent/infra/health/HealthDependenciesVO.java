package com.teachingagent.infra.health;

public record HealthDependenciesVO(String database, String redis, String objectStorage, String searchEngine) {
}
