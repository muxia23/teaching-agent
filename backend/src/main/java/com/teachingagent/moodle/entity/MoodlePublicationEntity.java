package com.teachingagent.moodle.entity;

import java.time.OffsetDateTime;

public class MoodlePublicationEntity {
    private String id;
    private String projectId;
    private Long moodleCourseId;
    private String courseUrl;
    private String status;
    private String fileNames;
    private String errorMessage;
    private OffsetDateTime createdAt;

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getProjectId() { return projectId; }
    public void setProjectId(String projectId) { this.projectId = projectId; }
    public Long getMoodleCourseId() { return moodleCourseId; }
    public void setMoodleCourseId(Long moodleCourseId) { this.moodleCourseId = moodleCourseId; }
    public String getCourseUrl() { return courseUrl; }
    public void setCourseUrl(String courseUrl) { this.courseUrl = courseUrl; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public String getFileNames() { return fileNames; }
    public void setFileNames(String fileNames) { this.fileNames = fileNames; }
    public String getErrorMessage() { return errorMessage; }
    public void setErrorMessage(String errorMessage) { this.errorMessage = errorMessage; }
    public OffsetDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(OffsetDateTime createdAt) { this.createdAt = createdAt; }
}
