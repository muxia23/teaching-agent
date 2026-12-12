package com.teachingagent.auth.service;

import com.teachingagent.auth.dto.SessionCreateRequest;
import com.teachingagent.auth.dto.SessionTokenBundleVO;
import com.teachingagent.auth.dto.UserSummaryVO;
import com.teachingagent.auth.entity.SessionEntity;
import com.teachingagent.auth.repository.SessionRepository;
import com.teachingagent.auth.security.CurrentUser;
import com.teachingagent.common.error.ErrorCode;
import com.teachingagent.common.exception.AppException;
import com.teachingagent.infra.cache.SessionCacheStore;
import com.teachingagent.infra.time.TimeProvider;
import com.teachingagent.user.entity.UserEntity;
import com.teachingagent.user.repository.UserRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;

@Service
public class SessionService {

    private final UserRepository userRepository;
    private final SessionRepository sessionRepository;
    private final SessionCacheStore sessionCacheStore;
    private final TimeProvider timeProvider;
    private final PasswordEncoder passwordEncoder;
    private final int accessTtlSeconds;
    private final int refreshTtlSeconds;
    private final boolean demoUserEnabled;

    public SessionService(UserRepository userRepository,
                          SessionRepository sessionRepository,
                          SessionCacheStore sessionCacheStore,
                          TimeProvider timeProvider,
                          PasswordEncoder passwordEncoder,
                          @Value("${app.security.access-token-expire-seconds}") int accessTtlSeconds,
                          @Value("${app.security.refresh-token-expire-seconds}") int refreshTtlSeconds,
                          @Value("${app.auth.demo-user.enabled:true}") boolean demoUserEnabled) {
        this.userRepository = userRepository;
        this.sessionRepository = sessionRepository;
        this.sessionCacheStore = sessionCacheStore;
        this.timeProvider = timeProvider;
        this.passwordEncoder = passwordEncoder;
        this.accessTtlSeconds = accessTtlSeconds;
        this.refreshTtlSeconds = refreshTtlSeconds;
        this.demoUserEnabled = demoUserEnabled;
    }

    @Transactional
    public SessionTokenBundleVO createSession(SessionCreateRequest request) {
        UserEntity user = userRepository.findByEmailOrUsername(normalizeLoginId(request.email()))
                .orElseThrow(() -> new AppException(ErrorCode.UNAUTHORIZED, "邮箱或密码错误"));
        if (isBuiltInDemoUser(user) && !demoUserEnabled) {
            throw new AppException(ErrorCode.UNAUTHORIZED, "当前部署环境未开放内置演示账号，请使用初始化账号登录");
        }
        if (!matchesPassword(request.password(), user.getPasswordHash())) {
            throw new AppException(ErrorCode.UNAUTHORIZED, "邮箱或密码错误");
        }
        upgradeLegacyPasswordIfNeeded(user, request.password());
        return createTokenBundle(user);
    }

    public SessionTokenBundleVO createSessionForUser(UserEntity user) {
        return createTokenBundle(user);
    }

    @Transactional
    public SessionTokenBundleVO refreshSession(String refreshToken) {
        SessionEntity session = sessionRepository.findByRefreshToken(refreshToken)
                .orElseThrow(() -> new AppException(ErrorCode.UNAUTHORIZED, "refreshToken 无效"));
        if (session.getRefreshExpiresAt().isBefore(timeProvider.now())) {
            throw new AppException(ErrorCode.UNAUTHORIZED, "refreshToken 已过期");
        }
        UserEntity user = userRepository.findById(session.getUserId())
                .orElseThrow(() -> new AppException(ErrorCode.USER_NOT_FOUND));
        sessionRepository.revokeById(session.getId(), timeProvider.now());
        sessionCacheStore.delete(session.getAccessToken());
        return createTokenBundle(user);
    }

    @Transactional
    public void logoutCurrentSession(String accessToken) {
        if (accessToken == null || accessToken.isBlank()) {
            throw new AppException(ErrorCode.UNAUTHORIZED);
        }
        boolean revoked = sessionRepository.revokeByAccessToken(accessToken, timeProvider.now());
        if (!revoked) {
            throw new AppException(ErrorCode.SESSION_NOT_FOUND, "当前会话不存在或已失效");
        }
        sessionCacheStore.delete(accessToken);
    }

    public Optional<CurrentUser> resolveUserByAccessToken(String accessToken) {
        Optional<CurrentUser> cached = sessionCacheStore.get(accessToken);
        if (cached.isPresent()) {
            return cached;
        }
        Optional<SessionEntity> sessionOptional = sessionRepository.findByAccessToken(accessToken);
        if (sessionOptional.isEmpty()) {
            return Optional.empty();
        }
        SessionEntity session = sessionOptional.get();
        if (session.getAccessExpiresAt().isBefore(timeProvider.now())) {
            return Optional.empty();
        }
        Optional<UserEntity> userOptional = userRepository.findById(session.getUserId());
        if (userOptional.isEmpty()) {
            return Optional.empty();
        }
        UserEntity user = userOptional.get();
        CurrentUser currentUser = new CurrentUser(user.getId(), user.getUsername(), user.getRole(), user.getName());
        sessionCacheStore.save(accessToken, currentUser, Duration.ofSeconds(accessTtlSeconds));
        return Optional.of(currentUser);
    }

    private SessionTokenBundleVO createTokenBundle(UserEntity user) {
        OffsetDateTime now = timeProvider.now();
        String sessionId = "ses_" + shortId();
        String accessToken = "acc_" + UUID.randomUUID().toString().replace("-", "");
        String refreshToken = "ref_" + UUID.randomUUID().toString().replace("-", "");

        SessionEntity session = new SessionEntity();
        session.setId(sessionId);
        session.setUserId(user.getId());
        session.setAccessToken(accessToken);
        session.setRefreshToken(refreshToken);
        session.setAccessExpiresAt(now.plusSeconds(accessTtlSeconds));
        session.setRefreshExpiresAt(now.plusSeconds(refreshTtlSeconds));
        session.setStatus("ACTIVE");
        session.setCreatedAt(now);
        session.setUpdatedAt(now);
        sessionRepository.save(session);

        CurrentUser currentUser = new CurrentUser(user.getId(), user.getUsername(), user.getRole(), user.getName());
        sessionCacheStore.save(accessToken, currentUser, Duration.ofSeconds(accessTtlSeconds));

        return new SessionTokenBundleVO(
                "Bearer",
                accessToken,
                accessTtlSeconds,
                refreshToken,
                refreshTtlSeconds,
                new UserSummaryVO(user.getId(), user.getName())
        );
    }

    private String shortId() {
        return UUID.randomUUID().toString().replace("-", "").substring(0, 12);
    }

    private String normalizeLoginId(String loginId) {
        if (loginId == null) {
            return "";
        }
        String normalized = loginId.trim();
        if (normalized.contains("@")) {
            return normalized.toLowerCase();
        }
        return normalized;
    }

    private boolean matchesPassword(String rawPassword, String storedPasswordHash) {
        if (storedPasswordHash == null || storedPasswordHash.isBlank()) {
            return false;
        }
        if (isEncodedPassword(storedPasswordHash)) {
            return passwordEncoder.matches(rawPassword, storedPasswordHash);
        }
        return rawPassword != null && rawPassword.equals(storedPasswordHash);
    }

    private void upgradeLegacyPasswordIfNeeded(UserEntity user, String rawPassword) {
        if (user == null || rawPassword == null || isEncodedPassword(user.getPasswordHash())) {
            return;
        }
        userRepository.updatePasswordHash(user.getId(), passwordEncoder.encode(rawPassword));
        user.setPasswordHash("**upgraded**");
    }

    private boolean isEncodedPassword(String storedPasswordHash) {
        if (storedPasswordHash == null || storedPasswordHash.isBlank()) {
            return false;
        }
        return storedPasswordHash.startsWith("$2a$")
                || storedPasswordHash.startsWith("$2b$")
                || storedPasswordHash.startsWith("$2y$");
    }

    private boolean isBuiltInDemoUser(UserEntity user) {
        return user != null && "usr_1001".equals(user.getId());
    }
}
