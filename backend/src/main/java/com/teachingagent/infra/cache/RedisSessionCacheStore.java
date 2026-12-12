package com.teachingagent.infra.cache;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.teachingagent.auth.security.CurrentUser;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Primary;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.Optional;

@Component
@Primary
@ConditionalOnProperty(name = "app.session.store", havingValue = "redis")
public class RedisSessionCacheStore implements SessionCacheStore {

    private final StringRedisTemplate redisTemplate;
    private final ObjectMapper objectMapper;

    public RedisSessionCacheStore(StringRedisTemplate redisTemplate, ObjectMapper objectMapper) {
        this.redisTemplate = redisTemplate;
        this.objectMapper = objectMapper;
    }

    @Override
    public void save(String accessToken, CurrentUser user, Duration ttl) {
        try {
            redisTemplate.opsForValue().set(key(accessToken), objectMapper.writeValueAsString(user), ttl);
        } catch (JsonProcessingException ignored) {
        }
    }

    @Override
    public Optional<CurrentUser> get(String accessToken) {
        try {
            String value = redisTemplate.opsForValue().get(key(accessToken));
            return value == null ? Optional.empty() : Optional.of(objectMapper.readValue(value, CurrentUser.class));
        } catch (Exception ex) {
            return Optional.empty();
        }
    }

    @Override
    public void delete(String accessToken) {
        redisTemplate.delete(key(accessToken));
    }

    private String key(String accessToken) {
        return "session:access:" + accessToken;
    }
}
