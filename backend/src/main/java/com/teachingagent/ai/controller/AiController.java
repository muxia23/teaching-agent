package com.teachingagent.ai.controller;

import com.teachingagent.ai.dto.AiUnderstandingResult;
import com.teachingagent.ai.dto.UserInstructionRequest;
import com.teachingagent.ai.service.AiService;
import com.teachingagent.common.api.ApiResponse;
import com.teachingagent.common.trace.TraceIdContext;
import jakarta.validation.Valid;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Validated
public class AiController {

    private final AiService aiService;

    public AiController(AiService aiService) {
        this.aiService = aiService;
    }

    @PostMapping("/ai/understand")
    public ApiResponse<AiUnderstandingResult> forwardToAi(@RequestBody @Valid UserInstructionRequest request) {
        return ApiResponse.success(TraceIdContext.get(), aiService.understand(request));
    }
}
