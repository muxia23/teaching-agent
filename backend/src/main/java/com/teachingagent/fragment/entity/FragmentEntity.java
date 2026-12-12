package com.teachingagent.fragment.entity;

import java.time.OffsetDateTime;

public class FragmentEntity {
    private String id;
    private String projectId;
    private String materialId;
    private String parseJobId;
    private String sourceType;
    private Integer sequenceNo;
    private String contentSummary;
    private String anchorJson;
    private Integer tokenCount;
    private String materialTitle;
    private String fragmentType;
    private String anchorType;
    private String locationLabel;
    private Integer pageNumber;
    private Integer paragraphIndex;
    private Integer headingLevel;
    private Integer slideNumber;
    private Integer blockIndex;
    private Long timestampStartMs;
    private Long timestampEndMs;
    private String snippet;
    private Double score;
    private String contentText;
    private String keywords;
    private String speaker;
    private Double ocrConfidence;
    private String metadataLanguage;
    private OffsetDateTime createdAt;
    private OffsetDateTime updatedAt;

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getProjectId() { return projectId; }
    public void setProjectId(String projectId) { this.projectId = projectId; }
    public String getMaterialId() { return materialId; }
    public void setMaterialId(String materialId) { this.materialId = materialId; }
    public String getParseJobId() { return parseJobId; }
    public void setParseJobId(String parseJobId) { this.parseJobId = parseJobId; }
    public String getSourceType() { return sourceType; }
    public void setSourceType(String sourceType) { this.sourceType = sourceType; }
    public Integer getSequenceNo() { return sequenceNo; }
    public void setSequenceNo(Integer sequenceNo) { this.sequenceNo = sequenceNo; }
    public String getContentSummary() { return contentSummary; }
    public void setContentSummary(String contentSummary) { this.contentSummary = contentSummary; }
    public String getAnchorJson() { return anchorJson; }
    public void setAnchorJson(String anchorJson) { this.anchorJson = anchorJson; }
    public Integer getTokenCount() { return tokenCount; }
    public void setTokenCount(Integer tokenCount) { this.tokenCount = tokenCount; }
    public String getMaterialTitle() { return materialTitle; }
    public void setMaterialTitle(String materialTitle) { this.materialTitle = materialTitle; }
    public String getFragmentType() { return fragmentType; }
    public void setFragmentType(String fragmentType) { this.fragmentType = fragmentType; }
    public String getAnchorType() { return anchorType; }
    public void setAnchorType(String anchorType) { this.anchorType = anchorType; }
    public String getLocationLabel() { return locationLabel; }
    public void setLocationLabel(String locationLabel) { this.locationLabel = locationLabel; }
    public Integer getPageNumber() { return pageNumber; }
    public void setPageNumber(Integer pageNumber) { this.pageNumber = pageNumber; }
    public Integer getParagraphIndex() { return paragraphIndex; }
    public void setParagraphIndex(Integer paragraphIndex) { this.paragraphIndex = paragraphIndex; }
    public Integer getHeadingLevel() { return headingLevel; }
    public void setHeadingLevel(Integer headingLevel) { this.headingLevel = headingLevel; }
    public Integer getSlideNumber() { return slideNumber; }
    public void setSlideNumber(Integer slideNumber) { this.slideNumber = slideNumber; }
    public Integer getBlockIndex() { return blockIndex; }
    public void setBlockIndex(Integer blockIndex) { this.blockIndex = blockIndex; }
    public Long getTimestampStartMs() { return timestampStartMs; }
    public void setTimestampStartMs(Long timestampStartMs) { this.timestampStartMs = timestampStartMs; }
    public Long getTimestampEndMs() { return timestampEndMs; }
    public void setTimestampEndMs(Long timestampEndMs) { this.timestampEndMs = timestampEndMs; }
    public String getSnippet() { return snippet; }
    public void setSnippet(String snippet) { this.snippet = snippet; }
    public Double getScore() { return score; }
    public void setScore(Double score) { this.score = score; }
    public String getContentText() { return contentText; }
    public void setContentText(String contentText) { this.contentText = contentText; }
    public String getKeywords() { return keywords; }
    public void setKeywords(String keywords) { this.keywords = keywords; }
    public String getSpeaker() { return speaker; }
    public void setSpeaker(String speaker) { this.speaker = speaker; }
    public Double getOcrConfidence() { return ocrConfidence; }
    public void setOcrConfidence(Double ocrConfidence) { this.ocrConfidence = ocrConfidence; }
    public String getMetadataLanguage() { return metadataLanguage; }
    public void setMetadataLanguage(String metadataLanguage) { this.metadataLanguage = metadataLanguage; }
    public OffsetDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(OffsetDateTime createdAt) { this.createdAt = createdAt; }
    public OffsetDateTime getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(OffsetDateTime updatedAt) { this.updatedAt = updatedAt; }
}
