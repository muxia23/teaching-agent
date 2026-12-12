package com.teachingagent.infra.cache;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Primary;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.util.Optional;

@Component
@Primary
@ConditionalOnProperty(name = "app.session.store", havingValue = "redis")
public class RedisParseJobStateStore implements ParseJobStateStore {

    private final StringRedisTemplate redisTemplate;

    public RedisParseJobStateStore(StringRedisTemplate redisTemplate) {
        this.redisTemplate = redisTemplate;
    }

    @Override
    public void saveStage(String parseJobId, String stage) {
        redisTemplate.opsForValue().set(key(parseJobId), stage);
    }

    @Override
    public Optional<String> getStage(String parseJobId) {
        try {
            return Optional.ofNullable(redisTemplate.opsForValue().get(key(parseJobId)));
        } catch (Exception ex) {
            return Optional.empty();
        }
    }

    private String key(String parseJobId) {
        return "parse:stage:" + parseJobId;
    }
}
