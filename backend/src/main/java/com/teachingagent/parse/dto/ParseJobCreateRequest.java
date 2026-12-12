package com.teachingagent.parse.dto;

import jakarta.validation.constraints.NotEmpty;

import java.util.List;

public record ParseJobCreateRequest(@NotEmpty List<String> materialIds, String jobType, String parseMode, ParseJobOptionsVO options) {
}
