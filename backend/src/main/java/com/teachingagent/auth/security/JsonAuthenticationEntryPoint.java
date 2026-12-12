package com.teachingagent.auth.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.teachingagent.common.api.ErrorResponse;
import com.teachingagent.common.error.ErrorCode;
import com.teachingagent.common.trace.TraceIdContext;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.MediaType;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.time.OffsetDateTime;
import java.util.List;

@Component
public class JsonAuthenticationEntryPoint implements AuthenticationEntryPoint {

    private final ObjectMapper objectMapper;

    public JsonAuthenticationEntryPoint(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    @Override
    public void commence(HttpServletRequest request, HttpServletResponse response, AuthenticationException authException)
            throws IOException, ServletException {
        ErrorCode code = ErrorCode.UNAUTHORIZED;
        ErrorResponse body = new ErrorResponse(
                code.code(),
                code.defaultMessage(),
                TraceIdContext.get(),
                code.httpStatus().value(),
                code.errorType(),
                request.getRequestURI(),
                OffsetDateTime.now(),
                List.of(),
                "请先登录后再访问该资源"
        );
        response.setStatus(code.httpStatus().value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        objectMapper.writeValue(response.getWriter(), body);
    }
}
