package com.teachingagent.ai.service;

import com.teachingagent.ai.dto.AiUnderstandingRequest;
import com.teachingagent.ai.dto.AiUnderstandingResult;
import com.teachingagent.ai.dto.UserInstructionRequest;
import com.teachingagent.ai.provider.AiProviderRouter;
import com.teachingagent.common.error.ErrorCode;
import com.teachingagent.common.exception.AppException;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

@Service
public class AiService {

    private static final int MAX_TURNS = 6;
    private static final int MAX_TURN_LENGTH = 400;

    private final AiProviderRouter aiProviderRouter;

    public AiService(AiProviderRouter aiProviderRouter) {
        this.aiProviderRouter = aiProviderRouter;
    }

    public AiUnderstandingResult understand(UserInstructionRequest request) {
        AiUnderstandingResult response = aiProviderRouter.understand(new AiUnderstandingRequest(
                request.instruction(),
                limitTurns(request.turns()),
                request.fields()
        ));
        if (response == null) {
            throw new AppException(ErrorCode.SERVICE_UNAVAILABLE, "AI understand returned null response");
        }
        return response;
    }

    private static List<String> limitTurns(List<String> turns) {
        if (turns == null || turns.isEmpty()) {
            return List.of();
        }
        List<String> limited = new ArrayList<>();
        for (String turn : turns) {
            if (turn == null) {
                continue;
            }
            String trimmed = turn.trim();
            if (trimmed.isEmpty()) {
                continue;
            }
            if (trimmed.length() > MAX_TURN_LENGTH) {
                trimmed = trimmed.substring(0, MAX_TURN_LENGTH);
            }
            limited.add(trimmed);
            if (limited.size() == MAX_TURNS) {
                break;
            }
        }
        return List.copyOf(limited);
    }
}
