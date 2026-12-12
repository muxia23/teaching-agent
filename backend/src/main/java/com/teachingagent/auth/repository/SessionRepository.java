package com.teachingagent.auth.repository;

import com.teachingagent.auth.entity.SessionEntity;
import org.springframework.stereotype.Repository;

import java.time.OffsetDateTime;
import java.util.Optional;

@Repository
public class SessionRepository {

    private final SessionMapper sessionMapper;

    public SessionRepository(SessionMapper sessionMapper) {
        this.sessionMapper = sessionMapper;
    }

    public void save(SessionEntity entity) {
        sessionMapper.insert(entity);
    }

    public Optional<SessionEntity> findByAccessToken(String accessToken) {
        return Optional.ofNullable(sessionMapper.findByAccessToken(accessToken));
    }

    public Optional<SessionEntity> findByRefreshToken(String refreshToken) {
        return Optional.ofNullable(sessionMapper.findByRefreshToken(refreshToken));
    }

    public boolean revokeById(String id, OffsetDateTime updatedAt) {
        return sessionMapper.revokeById(id, updatedAt) > 0;
    }

    public boolean revokeByAccessToken(String accessToken, OffsetDateTime updatedAt) {
        return sessionMapper.revokeByAccessToken(accessToken, updatedAt) > 0;
    }
}
