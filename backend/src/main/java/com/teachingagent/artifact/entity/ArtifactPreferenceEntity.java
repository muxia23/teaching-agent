package com.teachingagent.artifact.entity;

import java.time.OffsetDateTime;

public class ArtifactPreferenceEntity {
    private String projectId;
    private String family;
    private String artifactId;
    private OffsetDateTime updatedAt;

    public String getProjectId() { return projectId; }
    public void setProjectId(String projectId) { this.projectId = projectId; }
    public String getFamily() { return family; }
    public void setFamily(String family) { this.family = family; }
    public String getArtifactId() { return artifactId; }
    public void setArtifactId(String artifactId) { this.artifactId = artifactId; }
    public OffsetDateTime getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(OffsetDateTime updatedAt) { this.updatedAt = updatedAt; }
}
