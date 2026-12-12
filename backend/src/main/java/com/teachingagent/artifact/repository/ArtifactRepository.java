package com.teachingagent.artifact.repository;

import com.teachingagent.artifact.entity.ArtifactEntity;
import com.teachingagent.generation.enums.GenerationOutputType;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public class ArtifactRepository {

    private final ArtifactMapper mapper;

    public ArtifactRepository(ArtifactMapper mapper) {
        this.mapper = mapper;
    }

    public void save(ArtifactEntity entity) {
        mapper.insert(entity);
    }

    public List<ArtifactEntity> listByProject(String projectId, String artifactType, String generationJobId, String sortDirection, int page, int pageSize) {
        int offset = (page - 1) * pageSize;
        return mapper.listByProject(projectId, artifactType, generationJobId, sortDirection, pageSize, offset);
    }

    public long countByProject(String projectId, String artifactType, String generationJobId) {
        return mapper.countByProject(projectId, artifactType, generationJobId);
    }

    public Optional<ArtifactEntity> findById(String id) {
        return Optional.ofNullable(mapper.findById(id));
    }

    public List<ArtifactEntity> listByGenerationJob(String generationJobId, int page, int pageSize) {
        int offset = (page - 1) * pageSize;
        return mapper.listByGenerationJob(generationJobId, pageSize, offset);
    }

    public long countByGenerationJob(String generationJobId) {
        return mapper.countByGenerationJob(generationJobId);
    }

    public int nextVersionNo(String projectId, String outputType) {
        List<String> artifactTypes = switch (outputType) {
            case "COURSEWARE", "SLIDE_DECK" -> List.of("COURSEWARE_PPTX", "COURSEWARE_SVG_PAGES", "COURSEWARE_PDF", "COURSEWARE_HTML", "COURSEWARE_MARKDOWN", "PPTX", "PDF", "MARKDOWN");
            case "GAME" -> List.of("GAME_HTML");
            case "ANIMATION" -> List.of("ANIMATION_HTML");
            default -> List.of();
        };
        if (artifactTypes.isEmpty()) {
            return 1;
        }
        Integer currentMax = mapper.findMaxVersionNoByProjectAndArtifactTypes(projectId, artifactTypes);
        return currentMax == null ? 1 : currentMax + 1;
    }

    public void deleteByGenerationJobId(String generationJobId) {
        mapper.deleteByGenerationJobId(generationJobId);
    }

    public List<ArtifactEntity> listPublishable(String projectId) {
        return mapper.listPublishable(projectId);
    }
}
