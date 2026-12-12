package com.teachingagent.ai.service;

import com.teachingagent.ai.provider.AiProviderHealth;
import com.teachingagent.ai.provider.AiProviderRouter;
import com.teachingagent.generation.dto.GenerationInputContext;
import org.springframework.stereotype.Service;

@Service
public class AiGenerationOrchestratorService {

    private final AiGenerationBridgeService bridgeService;
    private final AiProviderRouter aiProviderRouter;

    public AiGenerationOrchestratorService(AiGenerationBridgeService bridgeService,
                                           AiProviderRouter aiProviderRouter) {
        this.bridgeService = bridgeService;
        this.aiProviderRouter = aiProviderRouter;
    }

    public AiGeneratedSourceDraft generateCoursewareSource(GenerationInputContext context) {
        return bridgeService.generateCoursewareSource(context);
    }

    public AiGeneratedSourceDraft generateCoursewareSource(GenerationInputContext context, SlideProgressListener progress) {
        return bridgeService.generateCoursewareSource(context, progress);
    }

    public AiGeneratedSourceDraft generateGameSource(GenerationInputContext context) {
        return bridgeService.generateGameSource(context);
    }

    public AiGeneratedSourceDraft generateAnimationSource(GenerationInputContext context) {
        return bridgeService.generateAnimationSource(context);
    }

    public String provider() {
        return aiProviderRouter.provider();
    }

    public AiProviderHealth health() {
        return aiProviderRouter.health();
    }
}
