package com.teachingagent.user.controller;

import com.teachingagent.auth.dto.EmailVerificationCodeSendRequest;
import com.teachingagent.auth.dto.EmailVerificationCodeSendVO;
import com.teachingagent.auth.dto.SessionTokenBundleVO;
import com.teachingagent.common.api.ApiResponse;
import com.teachingagent.common.trace.TraceIdContext;
import com.teachingagent.user.dto.UserProfileVO;
import com.teachingagent.user.dto.UserRegisterRequest;
import com.teachingagent.user.service.UserService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class UserController {

    private final UserService userService;

    public UserController(UserService userService) {
        this.userService = userService;
    }
    //发送注册邮箱验证码
    @PostMapping("/users/register/email-verification-codes")
    public ResponseEntity<ApiResponse<EmailVerificationCodeSendVO>> sendRegisterVerificationCode(
            @RequestBody @Valid EmailVerificationCodeSendRequest request) {
        return ResponseEntity.accepted()
                .body(ApiResponse.success(TraceIdContext.get(), userService.sendRegisterVerificationCode(request)));
    }
    //邮箱注册并创建登录会话
    @PostMapping("/users/register")
    public ResponseEntity<ApiResponse<SessionTokenBundleVO>> register(@RequestBody @Valid UserRegisterRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success(TraceIdContext.get(), userService.register(request)));
    }
    //获取当前用户登陆信息
    @GetMapping("/users/me")
    public ApiResponse<UserProfileVO> getCurrentUser() {
        return ApiResponse.success(TraceIdContext.get(), userService.getCurrentUserProfile());
    }
}
