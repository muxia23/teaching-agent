package com.teachingagent.generation.entity;

import java.time.OffsetDateTime;

public class GenerationJobFragmentEntity {
    private String id;
    private String generationJobId;
    private String fragmentId;
    private Integer sequenceNo;
    private OffsetDateTime createdAt;

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getGenerationJobId() { return generationJobId; }
    public void setGenerationJobId(String generationJobId) { this.generationJobId = generationJobId; }
    public String getFragmentId() { return fragmentId; }
    public void setFragmentId(String fragmentId) { this.fragmentId = fragmentId; }
    public Integer getSequenceNo() { return sequenceNo; }
    public void setSequenceNo(Integer sequenceNo) { this.sequenceNo = sequenceNo; }
    public OffsetDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(OffsetDateTime createdAt) { this.createdAt = createdAt; }
}
