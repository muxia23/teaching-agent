package com.teachingagent.infra.adapter;

import com.aliyun.oss.OSS;
import com.aliyun.oss.OSSClientBuilder;
import com.aliyun.oss.ClientBuilderConfiguration;
import com.aliyun.oss.model.GeneratePresignedUrlRequest;
import com.aliyun.oss.model.ListObjectsV2Request;
import com.aliyun.oss.model.ObjectMetadata;
import com.aliyun.oss.model.OSSObject;
import com.aliyun.oss.model.PutObjectRequest;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.io.ByteArrayInputStream;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.MalformedURLException;
import java.net.URL;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Date;
import java.util.Locale;

@Component
@ConditionalOnProperty(name = "app.providers.object-storage", havingValue = "oss")
public class OssObjectStorageAdapter implements ObjectStorageAdapter {

    private final String endpoint;
    private final String publicEndpoint;
    private final String bucket;
    private final String accessKeyId;
    private final String accessKeySecret;

    public OssObjectStorageAdapter(
            @org.springframework.beans.factory.annotation.Value("${app.oss.endpoint:}") String endpoint,
            @org.springframework.beans.factory.annotation.Value("${app.oss.public-endpoint:}") String publicEndpoint,
            @org.springframework.beans.factory.annotation.Value("${app.oss.bucket:}") String bucket,
            @org.springframework.beans.factory.annotation.Value("${app.oss.access-key-id:}") String accessKeyId,
            @org.springframework.beans.factory.annotation.Value("${app.oss.access-key-secret:}") String accessKeySecret) {
        this.endpoint = endpoint;
        this.publicEndpoint = publicEndpoint;
        this.bucket = bucket;
        this.accessKeyId = accessKeyId;
        this.accessKeySecret = accessKeySecret;
    }

    @Override
    public StoredObject upload(String key, byte[] content, String contentType) {
        ensureConfigured();
        byte[] bytes = content == null ? new byte[0] : content;
        OSS ossClient = buildClient();
        try {
            ObjectMetadata metadata = new ObjectMetadata();
            metadata.setContentLength(bytes.length);
            if (contentType != null && !contentType.isBlank()) {
                metadata.setContentType(contentType);
            }
            PutObjectRequest request = new PutObjectRequest(bucket, key, new ByteArrayInputStream(bytes), metadata);
            String etag = ossClient.putObject(request).getETag();
            return new StoredObject("oss://" + bucket + "/" + key, etag);
        } catch (Exception ex) {
            throw new IllegalStateException("OSS upload failed: " + summarizeException(ex), ex);
        } finally {
            ossClient.shutdown();
        }
    }

    @Override
    public byte[] readObject(String storagePath) {
        ensureConfigured();
        String key = normalizePath(storagePath);
        OSS ossClient = buildClient();
        try (OSSObject object = ossClient.getObject(bucket, key)) {
            return object.getObjectContent().readAllBytes();
        } catch (IOException ex) {
            throw new IllegalStateException("OSS read failed: " + summarizeException(ex), ex);
        } catch (Exception ex) {
            throw new IllegalStateException("OSS read failed: " + summarizeException(ex), ex);
        } finally {
            ossClient.shutdown();
        }
    }

    @Override
    public InputStream readObjectStream(String storagePath) {
        ensureConfigured();
        String key = normalizePath(storagePath);
        OSS ossClient = buildClient();
        try {
            OSSObject object = ossClient.getObject(bucket, key);
            return new FilterInputStream(object.getObjectContent()) {
                @Override
                public void close() throws IOException {
                    try {
                        super.close();
                    } finally {
                        ossClient.shutdown();
                    }
                }
            };
        } catch (Exception ex) {
            ossClient.shutdown();
            throw new IllegalStateException("OSS read failed: " + summarizeException(ex), ex);
        }
    }

    @Override
    public void delete(String storagePath) {
        ensureConfigured();
        String key = normalizePath(storagePath);
        if (key.isBlank()) {
            return;
        }
        OSS ossClient = buildClient();
        try {
            ossClient.deleteObject(bucket, key);
        } catch (Exception ex) {
            throw new IllegalStateException("OSS delete failed: " + summarizeException(ex), ex);
        } finally {
            ossClient.shutdown();
        }
    }

    @Override
    public StoredObjectMetadata head(String storagePath) {
        ensureConfigured();
        String key = normalizePath(storagePath);
        if (key.isBlank()) {
            return null;
        }
        OSS ossClient = buildClient();
        try {
            if (!ossClient.doesObjectExist(bucket, key)) {
                return null;
            }
            ObjectMetadata metadata = ossClient.getObjectMetadata(bucket, key);
            return new StoredObjectMetadata(
                    "oss://" + bucket + "/" + key,
                    metadata == null ? null : metadata.getContentLength(),
                    metadata == null ? null : metadata.getContentType(),
                    metadata == null ? null : metadata.getETag()
            );
        } catch (Exception ex) {
            throw new IllegalStateException("OSS metadata probe failed: " + summarizeException(ex), ex);
        } finally {
            ossClient.shutdown();
        }
    }

    @Override
    public SignedAccessLink signGetLink(String storagePath, int expireSeconds) {
        ensureConfigured();
        String key = normalizePath(storagePath);
        OffsetDateTime expiresAt = OffsetDateTime.now(ZoneOffset.UTC).plusSeconds(expireSeconds);
        OSS ossClient = buildSigningClient();
        try {
            GeneratePresignedUrlRequest request = new GeneratePresignedUrlRequest(bucket, key);
            request.setExpiration(Date.from(expiresAt.toInstant()));
            URL signedUrl = ossClient.generatePresignedUrl(request);
            return new SignedAccessLink(signedUrl.toString(), "GET", expiresAt);
        } catch (Exception ex) {
            throw new IllegalStateException("OSS signed link generation failed: " + summarizeException(ex), ex);
        } finally {
            ossClient.shutdown();
        }
    }

    @Override
    public boolean isHealthy() {
        if (endpoint == null || endpoint.isBlank() || bucket == null || bucket.isBlank()
                || accessKeyId == null || accessKeyId.isBlank()
                || accessKeySecret == null || accessKeySecret.isBlank()) {
            return false;
        }
        OSS ossClient = null;
        try {
            ossClient = buildClient();
            ListObjectsV2Request request = new ListObjectsV2Request(bucket).withMaxKeys(1);
            ossClient.listObjectsV2(request);
            return true;
        } catch (Exception ex) {
            return false;
        } finally {
            if (ossClient != null) {
                ossClient.shutdown();
            }
        }
    }

    @Override
    public String provider() {
        return "oss";
    }

    private void ensureConfigured() {
        if (endpoint == null || endpoint.isBlank()
                || bucket == null || bucket.isBlank()
                || accessKeyId == null || accessKeyId.isBlank()
                || accessKeySecret == null || accessKeySecret.isBlank()) {
            throw new IllegalStateException("OSS real provider mode enabled but required credentials/config are missing");
        }
    }

    private OSS buildClient() {
        return buildClient(normalizedEndpoint());
    }

    private OSS buildSigningClient() {
        return buildClient(normalizedSigningEndpoint());
    }

    private OSS buildClient(String configuredEndpoint) {
        ClientBuilderConfiguration configuration = new ClientBuilderConfiguration();
        configuration.setSupportCname(shouldSupportCname(configuredEndpoint));
        return new OSSClientBuilder().build(configuredEndpoint, accessKeyId, accessKeySecret, configuration);
    }

    private String normalizedEndpoint() {
        return normalizeEndpoint(endpoint);
    }

    private String normalizedSigningEndpoint() {
        return hasText(publicEndpoint) ? normalizeEndpoint(publicEndpoint) : normalizedEndpoint();
    }

    private String normalizeEndpoint(String configuredEndpoint) {
        if (configuredEndpoint == null) {
            return "";
        }
        String trimmed = configuredEndpoint.trim();
        if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
            return trimmed;
        }
        return "https://" + trimmed.toLowerCase(Locale.ROOT);
    }

    private boolean shouldSupportCname(String configuredEndpoint) {
        if (!hasText(configuredEndpoint)) {
            return false;
        }
        try {
            URL endpointUrl = new URL(normalizeEndpoint(configuredEndpoint));
            String host = endpointUrl.getHost().toLowerCase(Locale.ROOT);
            return !host.endsWith(".aliyuncs.com");
        } catch (MalformedURLException ex) {
            return false;
        }
    }

    private boolean hasText(String value) {
        return value != null && !value.isBlank();
    }

    private String normalizePath(String storagePath) {
        if (storagePath == null) {
            return "";
        }
        if (storagePath.startsWith("oss://")) {
            int idx = storagePath.indexOf('/', 6);
            return idx > 0 ? storagePath.substring(idx + 1) : "";
        }
        if (storagePath.startsWith(bucket + "/")) {
            return storagePath.substring(bucket.length() + 1);
        }
        return storagePath;
    }

    private String summarizeException(Exception ex) {
        if (ex == null) {
            return "unknown";
        }
        String message = ex.getMessage();
        return message == null || message.isBlank() ? ex.getClass().getSimpleName() : message;
    }
}
