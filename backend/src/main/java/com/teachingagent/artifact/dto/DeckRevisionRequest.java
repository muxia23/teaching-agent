package com.teachingagent.artifact.dto;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * One change to a slide deck version. {@code index}/{@code toIndex} are 1-based slide positions.
 * <ul>
 *   <li>{@code edit}: replace slide {@code index} with {@code slide} (teacher-edited text)</li>
 *   <li>{@code rewrite}: AI rewrites slide {@code index} following {@code instruction}; {@code part}
 *       limits the change to {@code title}, {@code notes} or one slot (default: the whole slide)</li>
 *   <li>{@code insert}: AI writes a new slide after {@code index} (0 = at the start), optional {@code layout}</li>
 *   <li>{@code delete}: remove slide {@code index}</li>
 *   <li>{@code move}: move slide {@code index} to position {@code toIndex}</li>
 *   <li>{@code patch}: apply {@code patch}, a {@code Patch.v1} object, to slide {@code index} (see
 *       {@code SlidePatch}); rejected when the deck version or an element changed since it was written</li>
 *   <li>{@code lock} / {@code unlock}: lock or unlock {@code part} of slide {@code index} (the whole slide
 *       without a part); the AI does not change locked parts</li>
 * </ul>
 */
public record DeckRevisionRequest(
        @NotBlank(message = "Choose a slides version to edit.") String baseArtifactId,
        @NotBlank(message = "Choose what to change.") String operation,
        Integer index,
        Integer toIndex,
        JsonNode slide,
        @Size(max = 2000, message = "Keep the instruction under 2000 characters.") String instruction,
        String layout,
        String part,
        JsonNode patch
) {
}
