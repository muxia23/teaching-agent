import { isDemoMode } from "@/lib/env";
import { httpRequest, toJsonBody } from "@/services/api/http-client";
import type { AiUnderstandInput, AiUnderstandingResult, SuccessEnvelope } from "@/services/api/types";

export async function understandInstruction(input: AiUnderstandInput) {
  if (isDemoMode) {
    return {
      success: true,
      structuredParams: {
        instruction: input.instruction,
      },
      resultSummary: "Demo mode parsed the instruction.",
      warnings: [],
    } satisfies AiUnderstandingResult;
  }

  const response = await httpRequest<SuccessEnvelope<AiUnderstandingResult>>("/ai/understand", {
    method: "POST",
    ...toJsonBody(input),
  });

  return response.data;
}
