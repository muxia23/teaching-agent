package com.teachingagent.config;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.FlywayException;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.flyway.FlywayMigrationStrategy;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class FlywayConfigTest {

    @Test
    void shouldRepairAndRetryForInteractiveChecksumMismatch() {
        Flyway flyway = mock(Flyway.class);
        FlywayMigrationStrategy strategy = new FlywayConfig().flywayMigrationStrategy(true, "10,11,12,13,14");

        when(flyway.migrate())
                .thenThrow(new FlywayException("Validate failed: Migration checksum mismatch for migration version 10"))
                .thenReturn(null);

        strategy.migrate(flyway);

        verify(flyway, times(2)).migrate();
        verify(flyway).repair();
    }

    @Test
    void shouldNotRepairForNonChecksumFailure() {
        Flyway flyway = mock(Flyway.class);
        FlywayMigrationStrategy strategy = new FlywayConfig().flywayMigrationStrategy(true, "10,11,12,13,14");

        when(flyway.migrate()).thenThrow(new FlywayException("Unable to obtain connection"));

        try {
            strategy.migrate(flyway);
        } catch (FlywayException ex) {
            verify(flyway, times(1)).migrate();
            verify(flyway, times(0)).repair();
            return;
        }
        throw new AssertionError("Expected FlywayException to be thrown");
    }

    @Test
    void shouldNotRepairWhenAutoRepairDisabled() {
        Flyway flyway = mock(Flyway.class);
        FlywayMigrationStrategy strategy = new FlywayConfig().flywayMigrationStrategy(false, "6,7,10,11,12,13,14");

        when(flyway.migrate()).thenThrow(new FlywayException("Validate failed: Migration checksum mismatch for migration version 10"));

        try {
            strategy.migrate(flyway);
        } catch (FlywayException ex) {
            verify(flyway, times(1)).migrate();
            verify(flyway, times(0)).repair();
            org.assertj.core.api.Assertions.assertThat(ex.getMessage()).contains("FLYWAY_AUTO_REPAIR_ENABLED=true");
            return;
        }
        throw new AssertionError("Expected FlywayException to be thrown");
    }

    @Test
    void shouldRepairForCurrentLocalOnlyMigrationWhenConfigured() {
        Flyway flyway = mock(Flyway.class);
        FlywayMigrationStrategy strategy = new FlywayConfig().flywayMigrationStrategy(true, "14");

        when(flyway.migrate())
                .thenThrow(new FlywayException("Validate failed: Migration checksum mismatch for migration version 14"))
                .thenReturn(null);

        strategy.migrate(flyway);

        verify(flyway, times(2)).migrate();
        verify(flyway).repair();
    }
}
