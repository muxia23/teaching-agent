package com.teachingagent.project.entity;

import java.time.OffsetDateTime;

public class ProjectEntity {
    private String id;
    private String name;
    private String subject;
    private String gradeLevel;
    private String semester;
    private String chapterTitle;
    private String description;
    private String status;
    private String tags;
    private String ownerId;
    private String organizationId;
    private String visibility;
    private int materialCount;
    private int parsedMaterialCount;
    private int fragmentCount;
    private int parseJobCount;
    private int generationJobCount;
    private int artifactCount;
    private int interactiveResourceCount;
    private OffsetDateTime createdAt;
    private OffsetDateTime updatedAt;
    private boolean deleted;

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public String getSubject() { return subject; }
    public void setSubject(String subject) { this.subject = subject; }
    public String getGradeLevel() { return gradeLevel; }
    public void setGradeLevel(String gradeLevel) { this.gradeLevel = gradeLevel; }
    public String getSemester() { return semester; }
    public void setSemester(String semester) { this.semester = semester; }
    public String getChapterTitle() { return chapterTitle; }
    public void setChapterTitle(String chapterTitle) { this.chapterTitle = chapterTitle; }
    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public String getTags() { return tags; }
    public void setTags(String tags) { this.tags = tags; }
    public String getOwnerId() { return ownerId; }
    public void setOwnerId(String ownerId) { this.ownerId = ownerId; }
    public String getOrganizationId() { return organizationId; }
    public void setOrganizationId(String organizationId) { this.organizationId = organizationId; }
    public String getVisibility() { return visibility; }
    public void setVisibility(String visibility) { this.visibility = visibility; }
    public int getMaterialCount() { return materialCount; }
    public void setMaterialCount(int materialCount) { this.materialCount = materialCount; }
    public int getParsedMaterialCount() { return parsedMaterialCount; }
    public void setParsedMaterialCount(int parsedMaterialCount) { this.parsedMaterialCount = parsedMaterialCount; }
    public int getFragmentCount() { return fragmentCount; }
    public void setFragmentCount(int fragmentCount) { this.fragmentCount = fragmentCount; }
    public int getParseJobCount() { return parseJobCount; }
    public void setParseJobCount(int parseJobCount) { this.parseJobCount = parseJobCount; }
    public int getGenerationJobCount() { return generationJobCount; }
    public void setGenerationJobCount(int generationJobCount) { this.generationJobCount = generationJobCount; }
    public int getArtifactCount() { return artifactCount; }
    public void setArtifactCount(int artifactCount) { this.artifactCount = artifactCount; }
    public int getInteractiveResourceCount() { return interactiveResourceCount; }
    public void setInteractiveResourceCount(int interactiveResourceCount) { this.interactiveResourceCount = interactiveResourceCount; }
    public OffsetDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(OffsetDateTime createdAt) { this.createdAt = createdAt; }
    public OffsetDateTime getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(OffsetDateTime updatedAt) { this.updatedAt = updatedAt; }
    public boolean isDeleted() { return deleted; }
    public void setDeleted(boolean deleted) { this.deleted = deleted; }
}
