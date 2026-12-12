import { useMutation } from "@tanstack/react-query";

import { understandInstruction } from "@/services/api/ai-service";
import type { AiUnderstandInput } from "@/services/api/types";

export function useUnderstandInstructionMutation() {
  return useMutation({
    mutationFn: (input: AiUnderstandInput) => understandInstruction(input),
  });
}
