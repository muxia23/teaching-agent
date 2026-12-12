package com.teachingagent.mcp.common;

import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import java.time.Duration;

@Validated
@ConfigurationProperties(prefix = "app.mcp.ppt")
public class McpBackendProperties {

    private static final int DEFAULT_MAX_SOURCE_BYTES = 20 * 1024 * 1024;

    @NotBlank(message = "app.mcp.ppt.backend-base-url 不能为空")
    private String backendBaseUrl;

    private Duration connectTimeout = Duration.ofSeconds(5);

    private Duration readTimeout = Duration.ofSeconds(30);

    private Integer maxSourceBytes;

    private Integer maxMarkdownBytes;

    @Min(value = 1, message = "app.mcp.ppt.artifact-page-size 必须大于 0")
    private int artifactPageSize = 100;

    @Valid
    private Auth auth = new Auth();

    public String getBackendBaseUrl() {
        return backendBaseUrl;
    }

    public void setBackendBaseUrl(String backendBaseUrl) {
        this.backendBaseUrl = backendBaseUrl;
    }

    public Duration getConnectTimeout() {
        return connectTimeout;
    }

    public void setConnectTimeout(Duration connectTimeout) {
        this.connectTimeout = connectTimeout;
    }

    public Duration getReadTimeout() {
        return readTimeout;
    }

    public void setReadTimeout(Duration readTimeout) {
        this.readTimeout = readTimeout;
    }

    public int getMaxSourceBytes() {
        if (maxSourceBytes != null) {
            return maxSourceBytes;
        }
        if (maxMarkdownBytes != null) {
            return maxMarkdownBytes;
        }
        return DEFAULT_MAX_SOURCE_BYTES;
    }

    public void setMaxSourceBytes(Integer maxSourceBytes) {
        this.maxSourceBytes = maxSourceBytes;
    }

    public Integer getMaxMarkdownBytes() {
        return maxMarkdownBytes;
    }

    public void setMaxMarkdownBytes(Integer maxMarkdownBytes) {
        this.maxMarkdownBytes = maxMarkdownBytes;
    }

    public int getArtifactPageSize() {
        return artifactPageSize;
    }

    public void setArtifactPageSize(int artifactPageSize) {
        this.artifactPageSize = artifactPageSize;
    }

    public Auth getAuth() {
        return auth;
    }

    public void setAuth(Auth auth) {
        this.auth = auth;
    }

    @AssertTrue(message = "app.mcp.ppt.max-source-bytes 必须大于 0")
    public boolean isMaxSourceBytesValid() {
        return getMaxSourceBytes() > 0;
    }

    public static class Auth {

        private boolean bearerEnabled;

        private String bearerToken;

        public boolean isBearerEnabled() {
            return bearerEnabled;
        }

        public void setBearerEnabled(boolean bearerEnabled) {
            this.bearerEnabled = bearerEnabled;
        }

        public String getBearerToken() {
            return bearerToken;
        }

        public void setBearerToken(String bearerToken) {
            this.bearerToken = bearerToken;
        }

        @AssertTrue(message = "启用 Bearer Token 时必须配置 app.mcp.ppt.auth.bearer-token")
        public boolean isTokenValid() {
            return !bearerEnabled || (bearerToken != null && !bearerToken.isBlank());
        }
    }
}
