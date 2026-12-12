package com.teachingagent.infra.adapter;

import com.teachingagent.infra.time.TimeProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.time.OffsetDateTime;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Component
@ConditionalOnProperty(name = "app.providers.object-storage", havingValue = "stub", matchIfMissing = true)
public class MockObjectStorageAdapter implements ObjectStorageAdapter {

    private final Map<String, StoredContent> storedObjects = new ConcurrentHashMap<>();
    private final TimeProvider timeProvider;
    private final String contextPath;
    private final byte[] signingSecret;
    private final Path storageRoot;

    public MockObjectStorageAdapter(TimeProvider timeProvider,
                                    @Value("${server.servlet.context-path:/api/v1}") String contextPath,
                                    @Value("${app.storage.dir:}") String storageDir) {
        this.timeProvider = timeProvider;
        this.contextPath = normalizeContextPath(contextPath);
        this.signingSecret = ("mock-storage:" + this.contextPath).getBytes(StandardCharsets.UTF_8);
        this.storageRoot = openStorageRoot(storageDir);
    }

    @Override
    public StoredObject upload(String key, byte[] content, String contentType) {
        byte[] bytes = content == null ? new byte[0] : content.clone();
        String storagePath = "mock://teaching-materials/" + key;
        String storedType = contentType == null || contentType.isBlank() ? "application/octet-stream" : contentType;
        storedObjects.put(storagePath, new StoredContent(bytes, storedType, md5Hex(bytes)));
        writeToDisk(storagePath, bytes, storedType);
        return new StoredObject(storagePath, md5Hex(bytes));
    }

    @Override
    public byte[] readObject(String storagePath) {
        StoredContent content = lookup(storagePath);
        return content == null ? new byte[0] : content.bytes().clone();
    }

    @Override
    public void delete(String storagePath) {
        if (storagePath == null) {
            return;
        }
        storedObjects.remove(storagePath);
        Path file = resolve(storagePath);
        if (file == null) {
            return;
        }
        try {
            Files.deleteIfExists(file);
            Files.deleteIfExists(typePath(file));
        } catch (IOException ex) {
            throw new IllegalStateException("mock storage delete failed", ex);
        }
    }

    @Override
    public StoredObjectMetadata head(String storagePath) {
        StoredContent content = lookup(storagePath);
        if (content == null) {
            return null;
        }
        return new StoredObjectMetadata(
                storagePath,
                (long) content.bytes().length,
                content.contentType(),
                content.checksum()
        );
    }

    @Override
    public SignedAccessLink signGetLink(String storagePath, int expireSeconds) {
        OffsetDateTime expiresAt = timeProvider.now().plusSeconds(expireSeconds);
        long expiresAtEpoch = expiresAt.toEpochSecond();
        String signature = sign(storagePath, expiresAtEpoch);
        String url = contextPath + "/mock-storage/access?path="
                + urlEncode(storagePath)
                + "&expiresAt=" + expiresAtEpoch
                + "&sig=" + urlEncode(signature);
        return new SignedAccessLink(url, "GET", expiresAt);
    }

    @Override
    public String provider() {
        return "mock";
    }

    public boolean isValidAccess(String storagePath, long expiresAtEpoch, String signature) {
        if (storagePath == null || signature == null || expiresAtEpoch <= 0) {
            return false;
        }
        if (timeProvider.now().toEpochSecond() > expiresAtEpoch) {
            return false;
        }
        return MessageDigest.isEqual(
                sign(storagePath, expiresAtEpoch).getBytes(StandardCharsets.UTF_8),
                signature.getBytes(StandardCharsets.UTF_8)
        );
    }

    public String contentTypeOf(String storagePath) {
        StoredContent storedContent = lookup(storagePath);
        return storedContent == null ? "application/octet-stream" : storedContent.contentType();
    }

    private StoredContent lookup(String storagePath) {
        if (storagePath == null) {
            return null;
        }
        StoredContent cached = storedObjects.get(storagePath);
        if (cached != null) {
            return cached;
        }
        return loadFromDisk(storagePath);
    }

    private void writeToDisk(String storagePath, byte[] bytes, String contentType) {
        Path file = resolve(storagePath);
        if (file == null) {
            return;
        }
        try {
            Path parent = file.getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            Files.write(file, bytes);
            Files.writeString(typePath(file), contentType, StandardCharsets.UTF_8);
        } catch (IOException ex) {
            throw new IllegalStateException("storage write failed", ex);
        }
    }

    private StoredContent loadFromDisk(String storagePath) {
        Path file = resolve(storagePath);
        if (file == null || !Files.isRegularFile(file)) {
            return null;
        }
        try {
            byte[] bytes = Files.readAllBytes(file);
            String contentType = "application/octet-stream";
            Path typeFile = typePath(file);
            if (Files.isRegularFile(typeFile)) {
                String stored = Files.readString(typeFile, StandardCharsets.UTF_8).trim();
                if (!stored.isEmpty()) {
                    contentType = stored;
                }
            }
            StoredContent content = new StoredContent(bytes, contentType, md5Hex(bytes));
            storedObjects.put(storagePath, content);
            return content;
        } catch (NoSuchFileException ex) {
            return null;
        } catch (IOException ex) {
            throw new IllegalStateException("storage read failed", ex);
        }
    }

    private Path resolve(String storagePath) {
        if (storageRoot == null || storagePath == null) {
            return null;
        }
        String raw = storagePath.startsWith("mock://") ? storagePath.substring("mock://".length()) : storagePath;
        raw = raw.replace('\\', '/');
        Path resolved = storageRoot;
        for (String part : raw.split("/")) {
            if (part.isEmpty() || ".".equals(part) || "..".equals(part) || part.indexOf(':') >= 0) {
                continue;
            }
            resolved = resolved.resolve(part);
        }
        resolved = resolved.normalize();
        if (!resolved.startsWith(storageRoot) || resolved.equals(storageRoot)) {
            return null;
        }
        return resolved;
    }

    private static Path typePath(Path file) {
        return file.resolveSibling(file.getFileName().toString() + ".type");
    }

    private static Path openStorageRoot(String storageDir) {
        if (storageDir == null || storageDir.isBlank()) {
            return null;
        }
        Path root = Path.of(storageDir.trim()).toAbsolutePath().normalize();
        try {
            Files.createDirectories(root);
        } catch (IOException ex) {
            throw new IllegalStateException("storage directory unavailable", ex);
        }
        return root;
    }

    private String sign(String storagePath, long expiresAtEpoch) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(signingSecret, "HmacSHA256"));
            byte[] digest = mac.doFinal((storagePath + "|" + expiresAtEpoch).getBytes(StandardCharsets.UTF_8));
            StringBuilder builder = new StringBuilder();
            for (byte b : digest) {
                builder.append(String.format("%02x", b));
            }
            return builder.toString();
        } catch (Exception ex) {
            throw new IllegalStateException("mock storage sign failed", ex);
        }
    }

    private String urlEncode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }

    private String normalizeContextPath(String value) {
        if (value == null || value.isBlank()) {
            return "";
        }
        if ("/".equals(value.trim())) {
            return "";
        }
        return value.startsWith("/") ? value : "/" + value;
    }

    private String md5Hex(byte[] data) {
        try {
            MessageDigest md = MessageDigest.getInstance("MD5");
            byte[] digest = md.digest(data);
            StringBuilder builder = new StringBuilder();
            for (byte b : digest) {
                builder.append(String.format("%02x", b));
            }
            return builder.toString();
        } catch (Exception ex) {
            return "";
        }
    }

    private record StoredContent(byte[] bytes, String contentType, String checksum) {
    }
}
