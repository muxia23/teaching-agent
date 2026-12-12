package com.teachingagent.ai.dto;

public record LessonFieldSnapshot(
        String subject,
        String topic,
        String gradeLevel,
        Integer durationMinutes,
        String goals
) {
}
