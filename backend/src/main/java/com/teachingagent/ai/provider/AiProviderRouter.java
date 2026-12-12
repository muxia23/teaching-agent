package com.teachingagent.ai.provider;

import com.teachingagent.ai.dto.AiAnimationGenerateRequest;
import com.teachingagent.ai.dto.AiAnimationGenerateResponse;
import com.teachingagent.ai.dto.AiCoursewareGenerateRequest;
import com.teachingagent.ai.dto.AiSlideContentRequest;
import com.teachingagent.ai.dto.AiSlideContentResponse;
import com.teachingagent.ai.dto.AiSlideOutlineResponse;
import com.teachingagent.ai.dto.AiGameGenerateRequest;
import com.teachingagent.ai.dto.AiGameGenerateResponse;
import com.teachingagent.ai.dto.AiSemesterPlanRequest;
import com.teachingagent.ai.dto.AiSemesterPlanResponse;
import com.teachingagent.ai.dto.AiUnderstandingRequest;
import com.teachingagent.ai.dto.AiUnderstandingResult;
import org.springframework.stereotype.Component;

@Component
public class AiProviderRouter implements AiGenerationProvider {

    private final AiGenerationProvider delegate;

    public AiProviderRouter(AiGenerationProvider delegate) {
        this.delegate = delegate;
    }

    @Override
    public AiUnderstandingResult understand(AiUnderstandingRequest request) {
        return delegate.understand(request);
    }

    @Override
    public AiSlideOutlineResponse generateSlideOutline(AiCoursewareGenerateRequest request) {
        return delegate.generateSlideOutline(request);
    }

    @Override
    public AiSemesterPlanResponse generateSemesterPlan(AiSemesterPlanRequest request) {
        return delegate.generateSemesterPlan(request);
    }

    @Override
    public AiSlideContentResponse generateSlideContent(AiSlideContentRequest request) {
        return delegate.generateSlideContent(request);
    }

    @Override
    public AiSlideContentResponse generateSlideContent(AiSlideContentRequest request, Double temperature) {
        return delegate.generateSlideContent(request, temperature);
    }

    @Override
    public AiGameGenerateResponse generateGame(AiGameGenerateRequest request) {
        return delegate.generateGame(request);
    }

    @Override
    public AiAnimationGenerateResponse generateAnimation(AiAnimationGenerateRequest request) {
        return delegate.generateAnimation(request);
    }

    @Override
    public String provider() {
        return delegate.provider();
    }

    @Override
    public AiProviderHealth health() {
        return delegate.health();
    }
}
