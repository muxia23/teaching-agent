package com.teachingagent.artifact.dto;

import java.util.List;

/** The new slides version created by a deck revision. */
public record DeckRevisionVO(List<ArtifactVO> artifacts, int slideCount, List<String> warnings) {
}
