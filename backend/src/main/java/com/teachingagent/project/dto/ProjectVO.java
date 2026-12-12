package com.teachingagent.project.dto;

import com.teachingagent.auth.dto.UserSummaryVO;

import java.time.OffsetDateTime;
import java.util.List;

public record ProjectVO(
        String id,
        String name,
        String title,
        String subject,
        String gradeLevel,
        String stage,
        String semester,
        String chapterTitle,
        String description,
        String status,
        List<String> tags,
        String ownerUserId,
        UserSummaryVO owner,
        String organizationId,
        OrganizationSummaryVO organization,
        String visibility,
        String accessLevel,
        ProjectMetricsVO metrics,
        OffsetDateTime createdAt,
        OffsetDateTime updatedAt
) {
}
