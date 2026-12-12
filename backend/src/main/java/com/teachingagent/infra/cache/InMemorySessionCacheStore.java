package com.teachingagent.infra.cache;

import com.teachingagent.auth.security.CurrentUser;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

@Component
@Primary
@ConditionalOnProperty(name = "app.session.store", havingValue = "memory", matchIfMissing = true)
public class InMemorySessionCacheStore implements SessionCacheStore {
    private final Map<String, CacheEntry> cache = new ConcurrentHashMap<>();

    @Override
    public void save(String accessToken, CurrentUser user, Duration ttl) {
        cache.put(accessToken, new CacheEntry(user, Instant.now().plus(ttl)));
    }

    @Override
    public Optional<CurrentUser> get(String accessToken) {
        CacheEntry entry = cache.get(accessToken);
        if (entry == null || entry.expiredAt().isBefore(Instant.now())) {
            cache.remove(accessToken);
            return Optional.empty();
        }
        return Optional.of(entry.user());
    }

    @Override
    public void delete(String accessToken) {
        cache.remove(accessToken);
    }

    private record CacheEntry(CurrentUser user, Instant expiredAt) {
    }
}
