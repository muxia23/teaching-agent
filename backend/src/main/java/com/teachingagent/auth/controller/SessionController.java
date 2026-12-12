package com.teachingagent.auth.controller;

import com.teachingagent.auth.dto.SessionCreateRequest;
import com.teachingagent.auth.dto.SessionTokenBundleVO;
import com.teachingagent.auth.dto.SessionTokenCreateRequest;
import com.teachingagent.auth.service.SessionService;
import com.teachingagent.common.api.ApiResponse;
import com.teachingagent.common.trace.TraceIdContext;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
public class SessionController {

    private final SessionService sessionService;

    public SessionController(SessionService sessionService) {
        this.sessionService = sessionService;
    }
    //创建登陆会话
    @PostMapping("/sessions")
    public ResponseEntity<ApiResponse<SessionTokenBundleVO>> createSession(@RequestBody @Valid SessionCreateRequest request) {
        SessionTokenBundleVO data = sessionService.createSession(request);
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success(TraceIdContext.get(), data));
    }
    //创建新的访问令牌
    @PostMapping("/session-tokens")
    public ApiResponse<SessionTokenBundleVO> createSessionTokens(@RequestBody @Valid SessionTokenCreateRequest request) {
        SessionTokenBundleVO data = sessionService.refreshSession(request.refreshToken());
        return ApiResponse.success(TraceIdContext.get(), data);
    }

    @PostMapping("/sessions/refresh")
    public ApiResponse<SessionTokenBundleVO> refreshSession(@RequestBody @Valid SessionTokenCreateRequest request) {
        SessionTokenBundleVO data = sessionService.refreshSession(request.refreshToken());
        return ApiResponse.success(TraceIdContext.get(), data);
    }
    //注销当前会话
    @DeleteMapping("/sessions/current")
    public ResponseEntity<Void> deleteCurrentSession(@RequestHeader(name = "Authorization", required = false) String authorization) {
        String accessToken = authorization != null && authorization.startsWith("Bearer ")
                ? authorization.substring(7) : null;
        sessionService.logoutCurrentSession(accessToken);
        return ResponseEntity.noContent().build();
    }
}
