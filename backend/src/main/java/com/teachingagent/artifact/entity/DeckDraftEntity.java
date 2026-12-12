package com.teachingagent.artifact.entity;

import java.time.OffsetDateTime;

/** Unsaved slide edits of a lesson. {@code steps} is a JSON array, one rendered snapshot per change. */
public class DeckDraftEntity {
    private String projectId;
    private String baseArtifactId;
    private Integer changeCount;
    /** Steps at the end of {@code steps} that were undone and can be redone. */
    private Integer undoneCount;
    private String steps;
    private OffsetDateTime createdAt;
    private OffsetDateTime updatedAt;

    public String getProjectId() { return projectId; }
    public void setProjectId(String projectId) { this.projectId = projectId; }
    public String getBaseArtifactId() { return baseArtifactId; }
    public void setBaseArtifactId(String baseArtifactId) { this.baseArtifactId = baseArtifactId; }
    public Integer getChangeCount() { return changeCount; }
    public void setChangeCount(Integer changeCount) { this.changeCount = changeCount; }
    public Integer getUndoneCount() { return undoneCount == null ? 0 : undoneCount; }
    public void setUndoneCount(Integer undoneCount) { this.undoneCount = undoneCount; }
    public String getSteps() { return steps; }
    public void setSteps(String steps) { this.steps = steps; }
    public OffsetDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(OffsetDateTime createdAt) { this.createdAt = createdAt; }
    public OffsetDateTime getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(OffsetDateTime updatedAt) { this.updatedAt = updatedAt; }
}
