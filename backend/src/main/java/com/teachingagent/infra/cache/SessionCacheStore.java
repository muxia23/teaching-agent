package com.teachingagent.infra.cache;

import com.teachingagent.auth.security.CurrentUser;

import java.time.Duration;
import java.util.Optional;

public interface SessionCacheStore {
    void save(String accessToken, CurrentUser user, Duration ttl);

    Optional<CurrentUser> get(String accessToken);

    void delete(String accessToken);
}
