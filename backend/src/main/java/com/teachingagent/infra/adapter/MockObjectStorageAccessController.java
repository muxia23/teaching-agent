package com.teachingagent.infra.adapter;

import com.teachingagent.common.error.ErrorCode;
import com.teachingagent.common.exception.AppException;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.util.UriUtils;

import java.nio.charset.StandardCharsets;

@RestController
@ConditionalOnBean(MockObjectStorageAdapter.class)
public class MockObjectStorageAccessController {

    private final MockObjectStorageAdapter mockObjectStorageAdapter;

    public MockObjectStorageAccessController(MockObjectStorageAdapter mockObjectStorageAdapter) {
        this.mockObjectStorageAdapter = mockObjectStorageAdapter;
    }

    @GetMapping({"/mock-storage/access", "/api/v1/mock-storage/access"})
    public ResponseEntity<byte[]> access(@RequestParam("path") String storagePath,
                                         @RequestParam("expiresAt") long expiresAt,
                                         @RequestParam("sig") String signature) {
        String decodedStoragePath = UriUtils.decode(storagePath, StandardCharsets.UTF_8);
        if (!mockObjectStorageAdapter.isValidAccess(decodedStoragePath, expiresAt, signature)) {
            throw new AppException(ErrorCode.FORBIDDEN, "访问链接无效或已过期");
        }
        byte[] body = mockObjectStorageAdapter.readObject(decodedStoragePath);
        if (body == null || body.length == 0) {
            throw new AppException(ErrorCode.ARTIFACT_NOT_FOUND, "访问文件不存在");
        }
        String contentType = mockObjectStorageAdapter.contentTypeOf(decodedStoragePath);
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.parseMediaType(contentType));
        headers.setContentDisposition(ContentDisposition.inline().build());
        return ResponseEntity.ok().headers(headers).body(body);
    }
}
