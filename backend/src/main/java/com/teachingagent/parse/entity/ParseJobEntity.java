package com.teachingagent.parse.entity;

import java.time.OffsetDateTime;

public class ParseJobEntity {
    private String id;
    private String projectId;
    private String materialId;
    private String materialIds;
    private String jobType;
    private String parseMode;
    private String status;
    private int progress;
    private String stage;
    private OffsetDateTime createdAt;
    private OffsetDateTime updatedAt;
    private OffsetDateTime startedAt;
    private OffsetDateTime finishedAt;
    private String createdBy;
    private String errorMessage;
    private String resultSummary;
    private Integer totalMaterials;
    private Integer succeededMaterials;
    private Integer failedMaterials;
    private Integer totalFragments;
    private Integer totalCharacters;

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getProjectId() { return projectId; }
    public void setProjectId(String projectId) { this.projectId = projectId; }
    public String getMaterialId() { return materialId; }
    public void setMaterialId(String materialId) { this.materialId = materialId; }
    public String getMaterialIds() { return materialIds; }
    public void setMaterialIds(String materialIds) { this.materialIds = materialIds; }
    public String getJobType() { return jobType; }
    public void setJobType(String jobType) { this.jobType = jobType; }
    public String getParseMode() { return parseMode; }
    public void setParseMode(String parseMode) { this.parseMode = parseMode; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public int getProgress() { return progress; }
    public void setProgress(int progress) { this.progress = progress; }
    public String getStage() { return stage; }
    public void setStage(String stage) { this.stage = stage; }
    public OffsetDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(OffsetDateTime createdAt) { this.createdAt = createdAt; }
    public OffsetDateTime getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(OffsetDateTime updatedAt) { this.updatedAt = updatedAt; }
    public OffsetDateTime getStartedAt() { return startedAt; }
    public void setStartedAt(OffsetDateTime startedAt) { this.startedAt = startedAt; }
    public OffsetDateTime getFinishedAt() { return finishedAt; }
    public void setFinishedAt(OffsetDateTime finishedAt) { this.finishedAt = finishedAt; }
    public String getCreatedBy() { return createdBy; }
    public void setCreatedBy(String createdBy) { this.createdBy = createdBy; }
    public String getErrorMessage() { return errorMessage; }
    public void setErrorMessage(String errorMessage) { this.errorMessage = errorMessage; }
    public String getResultSummary() { return resultSummary; }
    public void setResultSummary(String resultSummary) { this.resultSummary = resultSummary; }
    public Integer getTotalMaterials() { return totalMaterials; }
    public void setTotalMaterials(Integer totalMaterials) { this.totalMaterials = totalMaterials; }
    public Integer getSucceededMaterials() { return succeededMaterials; }
    public void setSucceededMaterials(Integer succeededMaterials) { this.succeededMaterials = succeededMaterials; }
    public Integer getFailedMaterials() { return failedMaterials; }
    public void setFailedMaterials(Integer failedMaterials) { this.failedMaterials = failedMaterials; }
    public Integer getTotalFragments() { return totalFragments; }
    public void setTotalFragments(Integer totalFragments) { this.totalFragments = totalFragments; }
    public Integer getTotalCharacters() { return totalCharacters; }
    public void setTotalCharacters(Integer totalCharacters) { this.totalCharacters = totalCharacters; }
}
