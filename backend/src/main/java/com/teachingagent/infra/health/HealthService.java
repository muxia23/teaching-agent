package com.teachingagent.infra.health;

import com.teachingagent.common.error.ErrorCode;
import com.teachingagent.common.exception.AppException;
import com.teachingagent.infra.adapter.ObjectStorageAdapter;
import com.teachingagent.infra.adapter.SearchAdapter;
import com.teachingagent.infra.time.TimeProvider;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

@Service
public class HealthService {

    private final JdbcTemplate jdbcTemplate;
    private final org.springframework.data.redis.core.StringRedisTemplate redisTemplate;
    private final ObjectStorageAdapter objectStorageAdapter;
    private final SearchAdapter searchAdapter;
    private final TimeProvider timeProvider;

    public HealthService(JdbcTemplate jdbcTemplate,
                         org.springframework.data.redis.core.StringRedisTemplate redisTemplate,
                         ObjectStorageAdapter objectStorageAdapter,
                         SearchAdapter searchAdapter,
                         TimeProvider timeProvider) {
        this.jdbcTemplate = jdbcTemplate;
        this.redisTemplate = redisTemplate;
        this.objectStorageAdapter = objectStorageAdapter;
        this.searchAdapter = searchAdapter;
        this.timeProvider = timeProvider;
    }

    public HealthStatusVO status() {
        String db = probeDb() ? "UP" : "DOWN";
        String redis = probeRedis() ? "UP" : "DOWN";
        String objectStorage = objectStorageAdapter.isHealthy() ? "UP" : "DOWN";
        String searchEngine = searchAdapter.isHealthy() ? "UP" : "DOWN";
        String overall = ("UP".equals(db) && "UP".equals(redis) && "UP".equals(searchEngine) && "UP".equals(objectStorage))
                ? "UP" : "DEGRADED";

        if ("DOWN".equals(db)) {
            throw new AppException(ErrorCode.SERVICE_UNAVAILABLE, "数据库不可用");
        }

        return new HealthStatusVO(
                "teaching-backend",
                overall,
                timeProvider.now(),
                new HealthDependenciesVO(db, redis, objectStorage, searchEngine)
        );
    }

    private boolean probeDb() {
        try {
            Integer value = jdbcTemplate.queryForObject("SELECT 1", Integer.class);
            return value != null && value == 1;
        } catch (Exception ex) {
            return false;
        }
    }

    private boolean probeRedis() {
        try {
            String pong = redisTemplate.getConnectionFactory().getConnection().ping();
            return "PONG".equalsIgnoreCase(pong);
        } catch (Exception ex) {
            return false;
        }
    }
}
