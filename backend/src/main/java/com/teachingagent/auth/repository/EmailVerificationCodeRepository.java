package com.teachingagent.auth.repository;

import com.teachingagent.auth.entity.EmailVerificationCodeEntity;
import org.springframework.stereotype.Repository;

import java.time.OffsetDateTime;
import java.util.Optional;

@Repository
public class EmailVerificationCodeRepository {

    private final EmailVerificationCodeMapper mapper;

    public EmailVerificationCodeRepository(EmailVerificationCodeMapper mapper) {
        this.mapper = mapper;
    }

    public Optional<EmailVerificationCodeEntity> findLatestByEmailAndScene(String email, String scene) {
        return Optional.ofNullable(mapper.findLatestByEmailAndScene(email, scene));
    }

    public long countByEmailAndSceneSince(String email, String scene, OffsetDateTime since) {
        return mapper.countByEmailAndSceneSince(email, scene, since);
    }

    public void save(EmailVerificationCodeEntity entity) {
        mapper.insert(entity);
    }

    public void cancelPendingByEmailAndScene(String email, String scene, OffsetDateTime updatedAt) {
        mapper.cancelPendingByEmailAndScene(email, scene, updatedAt);
    }

    public boolean consume(String id, OffsetDateTime consumedAt, OffsetDateTime updatedAt) {
        return mapper.consume(id, consumedAt, updatedAt) > 0;
    }
}
