package com.teachingagent.auth.service;

import com.teachingagent.infra.time.TimeProvider;
import com.teachingagent.user.entity.UserEntity;
import com.teachingagent.user.enums.UserRole;
import com.teachingagent.user.repository.UserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import java.time.OffsetDateTime;
import java.util.UUID;

@Component
public class BootstrapUserInitializer implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(BootstrapUserInitializer.class);

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final TimeProvider timeProvider;
    private final boolean enabled;
    private final String username;
    private final String password;
    private final String name;
    private final String email;
    private final String role;

    public BootstrapUserInitializer(UserRepository userRepository,
                                    PasswordEncoder passwordEncoder,
                                    TimeProvider timeProvider,
                                    @Value("${app.auth.bootstrap-user.enabled:${auth.bootstrap-user.enabled:false}}") boolean enabled,
                                    @Value("${app.auth.bootstrap-user.username:${auth.bootstrap-user.username:}}") String username,
                                    @Value("${app.auth.bootstrap-user.password:${auth.bootstrap-user.password:}}") String password,
                                    @Value("${app.auth.bootstrap-user.name:${auth.bootstrap-user.name:Initial Admin}}") String name,
                                    @Value("${app.auth.bootstrap-user.email:${auth.bootstrap-user.email:}}") String email,
                                    @Value("${app.auth.bootstrap-user.role:${auth.bootstrap-user.role:ADMIN}}") String role) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.timeProvider = timeProvider;
        this.enabled = enabled;
        this.username = username;
        this.password = password;
        this.name = name;
        this.email = email;
        this.role = role;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (!enabled) {
            return;
        }
        String normalizedEmail = normalizeEmail(email);
        String normalizedUsername = username == null || username.isBlank()
                ? (normalizedEmail == null ? "" : normalizedEmail)
                : username.trim();
        String normalizedPassword = password == null ? "" : password;
        if (normalizedUsername.isBlank() || normalizedPassword.isBlank()) {
            throw new IllegalStateException(
                    "Bootstrap user enabled but login identity/password is blank. "
                            + "Set app.auth.bootstrap-user.username or app.auth.bootstrap-user.email with password. "
                            + "Legacy auth.bootstrap-user.* is also supported."
            );
        }
        if ((normalizedEmail != null && userRepository.findByEmail(normalizedEmail).isPresent())
                || userRepository.findByUsername(normalizedUsername).isPresent()) {
            log.info("Bootstrap user already exists: username={}, email={}", normalizedUsername, normalizedEmail);
            return;
        }

        OffsetDateTime now = timeProvider.now();
        UserEntity entity = new UserEntity();
        entity.setId("usr_" + UUID.randomUUID().toString().replace("-", "").substring(0, 12));
        entity.setUsername(normalizedUsername);
        entity.setPasswordHash(passwordEncoder.encode(normalizedPassword));
        entity.setName(name == null || name.isBlank() ? normalizedUsername : name.trim());
        entity.setEmail(normalizedEmail);
        entity.setRole(resolveRole(role).name());
        entity.setCreatedAt(now);
        entity.setUpdatedAt(now);
        userRepository.save(entity);
        log.info("Bootstrap user created: username={}, email={}, role={}", entity.getUsername(), entity.getEmail(), entity.getRole());
    }

    private UserRole resolveRole(String rawRole) {
        try {
            return UserRole.valueOf(rawRole == null ? "ADMIN" : rawRole.trim().toUpperCase());
        } catch (IllegalArgumentException ex) {
            throw new IllegalStateException("Unsupported bootstrap user role: " + rawRole, ex);
        }
    }

    private String normalizeEmail(String rawEmail) {
        if (rawEmail == null || rawEmail.isBlank()) {
            return null;
        }
        return rawEmail.trim().toLowerCase();
    }
}
