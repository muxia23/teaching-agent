package com.teachingagent.moodle;

import com.teachingagent.moodle.client.HttpMoodleClient;
import com.teachingagent.moodle.client.MoodleClient;
import com.teachingagent.moodle.client.UnconfiguredMoodleClient;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class MoodleClientConfiguration {

    @Bean
    public MoodleClient moodleClient(
            @Value("${app.moodle.base-url:}") String baseUrl,
            @Value("${app.moodle.public-url:}") String publicUrl,
            @Value("${app.moodle.token:}") String token,
            @Value("${app.moodle.connect-timeout-ms:15000}") int connectTimeoutMs,
            @Value("${app.moodle.read-timeout-ms:60000}") int readTimeoutMs) {
        return create(baseUrl, publicUrl, token, connectTimeoutMs, readTimeoutMs);
    }

    public static MoodleClient create(String baseUrl, String publicUrl, String token,
                                      int connectTimeoutMs, int readTimeoutMs) {
        if (isBlank(baseUrl) || isBlank(token)) {
            return new UnconfiguredMoodleClient();
        }
        String resolvedPublicUrl = isBlank(publicUrl) ? baseUrl : publicUrl;
        return new HttpMoodleClient(baseUrl, resolvedPublicUrl, token, connectTimeoutMs, readTimeoutMs);
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
