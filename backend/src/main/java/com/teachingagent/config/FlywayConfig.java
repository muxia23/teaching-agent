package com.teachingagent.config;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.FlywayException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.flyway.FlywayMigrationStrategy;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.Arrays;
import java.util.Set;
import java.util.stream.Collectors;

@Configuration
public class FlywayConfig {

    private static final Logger log = LoggerFactory.getLogger(FlywayConfig.class);

    @Bean
    public FlywayMigrationStrategy flywayMigrationStrategy(
            @Value("${app.flyway.auto-repair-enabled:false}") boolean autoRepairEnabled,
            @Value("${app.flyway.auto-repair-versions:6,7,10,11,12,13,14}") String autoRepairVersions) {
        Set<String> repairableVersions = Arrays.stream(autoRepairVersions.split(","))
                .map(String::trim)
                .filter(version -> !version.isBlank())
                .collect(Collectors.toSet());
        return flyway -> migrateWithConfiguredChecksumRepair(flyway, autoRepairEnabled, repairableVersions);
    }

    private void migrateWithConfiguredChecksumRepair(Flyway flyway,
                                                    boolean autoRepairEnabled,
                                                    Set<String> repairableVersions) {
        try {
            flyway.migrate();
        } catch (FlywayException ex) {
            if (!requiresConfiguredChecksumRepair(ex, repairableVersions)) {
                throw ex;
            }
            if (!autoRepairEnabled) {
                throw checksumRepairRequiredException(ex);
            }
            log.warn("Flyway checksum validation failed for a configured legacy migration version; auto-repair is enabled, retrying after repair");
            flyway.repair();
            flyway.migrate();
        }
    }

    private boolean requiresConfiguredChecksumRepair(FlywayException ex, Set<String> repairableVersions) {
        String message = ex.getMessage();
        if (message == null || !message.toLowerCase().contains("checksum")) {
            return false;
        }
        return repairableVersions.stream().anyMatch(version -> message.contains("version " + version));
    }

    private FlywayException checksumRepairRequiredException(FlywayException ex) {
        String guidance = "Flyway checksum mismatch detected for a configured legacy migration version. "
                + "For deploy acceptance, use the deploy profile default targeted auto-repair or set "
                + "FLYWAY_AUTO_REPAIR_ENABLED=true explicitly. For prod, validate backups and schema state "
                + "before running repair.";
        return new FlywayException(guidance + " Original error: " + ex.getMessage(), ex);
    }
}
