package com.teachingagent.moodle.dto;

import java.time.OffsetDateTime;

public record MoodlePublicationVO(
        String id,
        String projectId,
        Long moodleCourseId,
        String courseUrl,
        String status,
        String fileNames,
        String errorMessage,
        OffsetDateTime createdAt
) {
}
