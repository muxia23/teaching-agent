package com.teachingagent.auth.service;

import com.teachingagent.auth.dto.EmailVerificationCodeSendRequest;
import com.teachingagent.auth.dto.EmailVerificationCodeSendVO;
import com.teachingagent.auth.email.EmailMessage;
import com.teachingagent.auth.email.EmailSender;
import com.teachingagent.auth.entity.EmailVerificationCodeEntity;
import com.teachingagent.auth.enums.EmailVerificationScene;
import com.teachingagent.auth.enums.EmailVerificationStatus;
import com.teachingagent.auth.repository.EmailVerificationCodeRepository;
import com.teachingagent.common.error.ErrorCode;
import com.teachingagent.common.exception.AppException;
import com.teachingagent.infra.time.TimeProvider;
import com.teachingagent.user.repository.UserRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.OffsetDateTime;
import java.util.UUID;

@Service
public class EmailVerificationService {

    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private final EmailVerificationCodeRepository repository;
    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final EmailSender emailSender;
    private final TimeProvider timeProvider;
    private final int codeExpireSeconds;
    private final int resendCooldownSeconds;
    private final int maxSendPerHour;
    private final int codeLength;
    private final String subjectPrefix;

    public EmailVerificationService(EmailVerificationCodeRepository repository,
                                    UserRepository userRepository,
                                    PasswordEncoder passwordEncoder,
                                    EmailSender emailSender,
                                    TimeProvider timeProvider,
                                    @Value("${app.auth.email-verification.code-expire-seconds:300}") int codeExpireSeconds,
                                    @Value("${app.auth.email-verification.resend-cooldown-seconds:60}") int resendCooldownSeconds,
                                    @Value("${app.auth.email-verification.max-send-per-hour:5}") int maxSendPerHour,
                                    @Value("${app.auth.email-verification.code-length:6}") int codeLength,
                                    @Value("${app.auth.email-verification.subject-prefix:[Teaching Agent]}") String subjectPrefix) {
        this.repository = repository;
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.emailSender = emailSender;
        this.timeProvider = timeProvider;
        this.codeExpireSeconds = codeExpireSeconds;
        this.resendCooldownSeconds = resendCooldownSeconds;
        this.maxSendPerHour = maxSendPerHour;
        this.codeLength = codeLength;
        this.subjectPrefix = subjectPrefix;
        if (codeLength <= 0) {
            throw new IllegalArgumentException("app.auth.email-verification.code-length must be positive");
        }
    }

    @Transactional
    public EmailVerificationCodeSendVO sendRegisterCode(EmailVerificationCodeSendRequest request) {
        String email = normalizeEmail(request.email());
        ensureEmailNotRegistered(email);

        OffsetDateTime now = timeProvider.now();
        EmailVerificationScene scene = EmailVerificationScene.REGISTER;
        enforceRateLimit(email, scene, now);
        repository.cancelPendingByEmailAndScene(email, scene.name(), now);

        String code = generateVerificationCode();
        EmailVerificationCodeEntity entity = new EmailVerificationCodeEntity();
        entity.setId("evc_" + UUID.randomUUID().toString().replace("-", "").substring(0, 12));
        entity.setEmail(email);
        entity.setScene(scene.name());
        entity.setCodeHash(passwordEncoder.encode(code));
        entity.setStatus(EmailVerificationStatus.PENDING.name());
        entity.setExpiresAt(now.plusSeconds(codeExpireSeconds));
        entity.setConsumedAt(null);
        entity.setCreatedAt(now);
        entity.setUpdatedAt(now);
        repository.save(entity);

        emailSender.send(new EmailMessage(
                email,
                subjectPrefix + " 邮箱验证码",
                """
                        您的注册验证码为：%s

                        验证码 %d 秒内有效，请勿泄露给他人。
                        如果这不是您的操作，请忽略此邮件。
                        """.formatted(code, codeExpireSeconds)
        ));

        return new EmailVerificationCodeSendVO(email, scene.name(), emailSender.provider(), codeExpireSeconds, resendCooldownSeconds);
    }

    public void consumeRegisterCode(String email, String verificationCode) {
        String normalizedEmail = normalizeEmail(email);
        String normalizedCode = normalizeVerificationCode(verificationCode);
        OffsetDateTime now = timeProvider.now();
        EmailVerificationCodeEntity entity = repository.findLatestByEmailAndScene(normalizedEmail, EmailVerificationScene.REGISTER.name())
                .orElseThrow(() -> invalidCode());
        if (!EmailVerificationStatus.PENDING.name().equals(entity.getStatus())) {
            throw invalidCode();
        }
        if (entity.getExpiresAt() == null || entity.getExpiresAt().isBefore(now)) {
            throw invalidCode();
        }
        if (!passwordEncoder.matches(normalizedCode, entity.getCodeHash())) {
            throw invalidCode();
        }
        boolean updated = repository.consume(entity.getId(), now, now);
        if (!updated) {
            throw invalidCode();
        }
    }

    private void enforceRateLimit(String email, EmailVerificationScene scene, OffsetDateTime now) {
        repository.findLatestByEmailAndScene(email, scene.name()).ifPresent(latest -> {
            if (latest.getCreatedAt() != null && latest.getCreatedAt().plusSeconds(resendCooldownSeconds).isAfter(now)) {
                throw new AppException(
                        ErrorCode.RATE_LIMITED,
                        "验证码发送过于频繁，请稍后再试",
                        java.util.List.of(),
                        "同一邮箱需要等待冷却时间后才能重新发送验证码"
                );
            }
        });
        long sentInHour = repository.countByEmailAndSceneSince(email, scene.name(), now.minusHours(1));
        if (sentInHour >= maxSendPerHour) {
            throw new AppException(
                    ErrorCode.RATE_LIMITED,
                    "当前邮箱发送验证码次数已达上限，请一小时后再试",
                    java.util.List.of(),
                    "如果确实需要频繁发送，请联系管理员调整发送策略"
            );
        }
    }

    private void ensureEmailNotRegistered(String email) {
        if (userRepository.findByEmail(email).isPresent() || userRepository.findByUsername(email).isPresent()) {
            throw new AppException(ErrorCode.STATUS_CONFLICT, "当前邮箱已注册");
        }
    }

    private String normalizeEmail(String email) {
        return email == null ? "" : email.trim().toLowerCase();
    }

    private String normalizeVerificationCode(String verificationCode) {
        String normalized = verificationCode == null ? "" : verificationCode.trim();
        if (!normalized.matches("\\d{" + codeLength + "}")) {
            throw invalidCode();
        }
        return normalized;
    }

    private String generateVerificationCode() {
        StringBuilder builder = new StringBuilder(codeLength);
        for (int i = 0; i < codeLength; i++) {
            builder.append(SECURE_RANDOM.nextInt(10));
        }
        return builder.toString();
    }

    private AppException invalidCode() {
        return new AppException(ErrorCode.VALIDATION_ERROR, "验证码错误或已过期");
    }
}
