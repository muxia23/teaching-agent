package com.teachingagent.user.service;

import com.teachingagent.auth.dto.EmailVerificationCodeSendRequest;
import com.teachingagent.auth.dto.EmailVerificationCodeSendVO;
import com.teachingagent.auth.dto.SessionTokenBundleVO;
import com.teachingagent.auth.security.CurrentUser;
import com.teachingagent.auth.security.CurrentUserContext;
import com.teachingagent.auth.service.EmailVerificationService;
import com.teachingagent.auth.service.SessionService;
import com.teachingagent.common.error.ErrorCode;
import com.teachingagent.common.exception.AppException;
import com.teachingagent.user.dto.UserProfileVO;
import com.teachingagent.user.dto.UserRegisterRequest;
import com.teachingagent.user.entity.UserEntity;
import com.teachingagent.user.enums.UserRole;
import com.teachingagent.user.repository.UserRepository;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.UUID;

@Service
public class UserService {

    private final UserRepository userRepository;
    private final SessionService sessionService;
    private final EmailVerificationService emailVerificationService;
    private final PasswordEncoder passwordEncoder;
    private final com.teachingagent.infra.time.TimeProvider timeProvider;

    public UserService(UserRepository userRepository,
                       SessionService sessionService,
                       EmailVerificationService emailVerificationService,
                       PasswordEncoder passwordEncoder,
                       com.teachingagent.infra.time.TimeProvider timeProvider) {
        this.userRepository = userRepository;
        this.sessionService = sessionService;
        this.emailVerificationService = emailVerificationService;
        this.passwordEncoder = passwordEncoder;
        this.timeProvider = timeProvider;
    }

    public EmailVerificationCodeSendVO sendRegisterVerificationCode(EmailVerificationCodeSendRequest request) {
        return emailVerificationService.sendRegisterCode(request);
    }

    @Transactional
    public SessionTokenBundleVO register(UserRegisterRequest request) {
        String email = normalizeEmail(request.email());
        if (userRepository.findByEmail(email).isPresent() || userRepository.findByUsername(email).isPresent()) {
            throw new AppException(ErrorCode.STATUS_CONFLICT, "当前邮箱已注册");
        }
        emailVerificationService.consumeRegisterCode(email, request.verificationCode());

        OffsetDateTime now = timeProvider.now();
        UserEntity user = new UserEntity();
        user.setId("usr_" + UUID.randomUUID().toString().replace("-", "").substring(0, 12));
        user.setUsername(email);
        user.setPasswordHash(passwordEncoder.encode(request.password()));
        user.setName(request.name().trim());
        user.setEmail(email);
        user.setRole(UserRole.TEACHER.name());
        user.setCreatedAt(now);
        user.setUpdatedAt(now);
        userRepository.save(user);
        return sessionService.createSessionForUser(user);
    }

    public UserProfileVO getCurrentUserProfile() {
        CurrentUser currentUser = CurrentUserContext.get();
        if (currentUser == null) {
            throw new AppException(ErrorCode.UNAUTHORIZED);
        }
        UserEntity user = userRepository.findById(currentUser.id())
                .orElseThrow(() -> new AppException(ErrorCode.USER_NOT_FOUND));
        return new UserProfileVO(user.getId(), user.getUsername(), user.getName(), user.getEmail(), user.getRole(), user.getCreatedAt());
    }

    private String normalizeEmail(String email) {
        return email == null ? null : email.trim().toLowerCase();
    }
}
