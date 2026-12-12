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

public interface AiGenerationProvider {

    AiUnderstandingResult understand(AiUnderstandingRequest request);

    AiSlideOutlineResponse generateSlideOutline(AiCoursewareGenerateRequest request);

    AiSemesterPlanResponse generateSemesterPlan(AiSemesterPlanRequest request);

    AiSlideContentResponse generateSlideContent(AiSlideContentRequest request);

    /** Same, with a sampling temperature for this call; providers without one ignore it. */
    default AiSlideContentResponse generateSlideContent(AiSlideContentRequest request, Double temperature) {
        return generateSlideContent(request);
    }

    AiGameGenerateResponse generateGame(AiGameGenerateRequest request);

    AiAnimationGenerateResponse generateAnimation(AiAnimationGenerateRequest request);

    default String provider() {
        return "mock";
    }

    default AiProviderHealth health() {
        return new AiProviderHealth("MOCK", true, true, null, null, "mock provider active");
    }
}
