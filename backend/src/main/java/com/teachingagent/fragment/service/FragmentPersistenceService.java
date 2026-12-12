package com.teachingagent.fragment.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.teachingagent.fragment.entity.FragmentEntity;
import com.teachingagent.fragment.enums.FragmentAnchorType;
import com.teachingagent.fragment.enums.FragmentSourceType;
import com.teachingagent.fragment.enums.FragmentType;
import com.teachingagent.fragment.repository.FragmentRepository;
import com.teachingagent.infra.adapter.ElasticsearchSearchAdapter;
import com.teachingagent.infra.adapter.ParseEngineAdapter;
import com.teachingagent.infra.adapter.SearchAdapter;
import com.teachingagent.infra.time.TimeProvider;
import com.teachingagent.material.entity.MaterialEntity;
import com.teachingagent.parse.entity.ParseJobEntity;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.OffsetDateTime;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class FragmentPersistenceService {

    private static final Logger log = LoggerFactory.getLogger(FragmentPersistenceService.class);

    private final FragmentRepository fragmentRepository;
    private final TimeProvider timeProvider;
    private final ObjectMapper objectMapper;
    private final SearchAdapter searchAdapter;

    public FragmentPersistenceService(FragmentRepository fragmentRepository,
                                      TimeProvider timeProvider,
                                      ObjectMapper objectMapper,
                                      SearchAdapter searchAdapter) {
        this.fragmentRepository = fragmentRepository;
        this.timeProvider = timeProvider;
        this.objectMapper = objectMapper;
        this.searchAdapter = searchAdapter;
    }

    @Transactional
    public int persistForParseJob(ParseJobEntity parseJob,
                                  List<MaterialEntity> materials,
                                  List<ParseEngineAdapter.ParsedFragment> parsedFragments) {
        List<FragmentEntity> existingFragments = fragmentRepository.listByParseJobId(parseJob.getId());
        scheduleIndexDeletion(existingFragments.stream().map(FragmentEntity::getId).toList());
        fragmentRepository.deleteByParseJobId(parseJob.getId());
        Set<String> materialIdsToRefresh = materials.stream()
                .map(MaterialEntity::getId)
                .filter(id -> id != null && !id.isBlank())
                .collect(Collectors.toCollection(LinkedHashSet::new));
        scheduleMaterialIndexDeletion(parseJob.getProjectId(), materialIdsToRefresh);
        List<FragmentEntity> staleFragments = fragmentRepository.listByMaterialIds(List.copyOf(materialIdsToRefresh)).stream()
                .filter(fragment -> !parseJob.getId().equals(fragment.getParseJobId()))
                .toList();
        if (!staleFragments.isEmpty()) {
            fragmentRepository.deleteByMaterialIds(List.copyOf(materialIdsToRefresh));
        }
        if (parsedFragments == null || parsedFragments.isEmpty()) {
            return 0;
        }

        Map<String, MaterialEntity> materialMap = materials.stream()
                .collect(Collectors.toMap(MaterialEntity::getId, Function.identity(), (a, b) -> a));

        int saved = 0;
        List<SearchAdapter.FragmentDocument> fragmentDocuments = new java.util.ArrayList<>();
        for (ParseEngineAdapter.ParsedFragment parsed : parsedFragments) {
            MaterialEntity material = materialMap.get(parsed.materialId());
            if (material == null) {
                continue;
            }
            FragmentEntity entity = new FragmentEntity();
            entity.setId("frag_" + UUID.randomUUID().toString().replace("-", "").substring(0, 12));
            entity.setProjectId(parseJob.getProjectId());
            entity.setMaterialId(parsed.materialId());
            entity.setParseJobId(parseJob.getId());
            entity.setSourceType(normalizeSourceType(parsed.sourceType()));
            entity.setSequenceNo(parsed.sequenceNo());
            entity.setContentText(parsed.contentText());
            entity.setContentSummary(parsed.contentSummary());
            entity.setAnchorJson(parsed.anchorJson());
            entity.setTokenCount(parsed.tokenCount());
            entity.setMaterialTitle(material.getTitle());
            entity.setFragmentType(normalizeFragmentType(parsed.fragmentType()));
            entity.setSnippet(toSnippet(parsed.contentText()));
            entity.setScore(0.9);
            entity.setMetadataLanguage(material.getLanguage());
            entity.setCreatedAt(timeProvider.now());
            entity.setUpdatedAt(timeProvider.now());

            fillLegacyAnchorFields(entity, parsed.anchorJson(), entity.getSourceType(), entity.getFragmentType());
            fragmentRepository.save(entity);
            fragmentDocuments.add(toDocument(entity));
            saved++;
        }
        scheduleIndexUpsert(fragmentDocuments);
        return saved;
    }

    @Transactional
    public void clearByParseJobId(String parseJobId) {
        List<String> fragmentIds = fragmentRepository.listByParseJobId(parseJobId).stream()
                .map(FragmentEntity::getId)
                .toList();
        fragmentRepository.deleteByParseJobId(parseJobId);
        scheduleIndexDeletion(fragmentIds);
    }

    private void scheduleIndexUpsert(List<SearchAdapter.FragmentDocument> fragmentDocuments) {
        if (fragmentDocuments == null || fragmentDocuments.isEmpty()) {
            return;
        }
        runAfterCommit(() -> {
            try {
                if (searchAdapter instanceof ElasticsearchSearchAdapter elasticsearchSearchAdapter) {
                    elasticsearchSearchAdapter.indexFragments(fragmentDocuments);
                } else {
                    fragmentDocuments.forEach(searchAdapter::indexFragment);
                }
            } catch (RuntimeException ex) {
                log.warn("Failed to bulk sync fragments to search index", ex);
            }
        });
    }

    private void scheduleIndexDeletion(List<String> fragmentIds) {
        if (fragmentIds == null || fragmentIds.isEmpty()) {
            return;
        }
        if (!(searchAdapter instanceof ElasticsearchSearchAdapter elasticsearchSearchAdapter)) {
            return;
        }
        runAfterCommit(() -> {
            try {
                elasticsearchSearchAdapter.deleteFragments(fragmentIds);
            } catch (RuntimeException ex) {
                log.warn("Failed to delete fragments from search index after commit", ex);
            }
        });
    }

    private void scheduleMaterialIndexDeletion(String projectId, Set<String> materialIds) {
        if (projectId == null || projectId.isBlank() || materialIds == null || materialIds.isEmpty()) {
            return;
        }
        if (!(searchAdapter instanceof ElasticsearchSearchAdapter elasticsearchSearchAdapter)) {
            return;
        }
        List<String> materialIdList = List.copyOf(materialIds);
        runAfterCommit(() -> {
            try {
                elasticsearchSearchAdapter.deleteFragmentsByProjectAndMaterialIds(projectId, materialIdList);
            } catch (RuntimeException ex) {
                log.warn("Failed to delete fragments for project {} materials {} from search index after commit",
                        projectId, materialIdList, ex);
            }
        });
    }

    private void runAfterCommit(Runnable action) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    action.run();
                }
            });
            return;
        }
        action.run();
    }

    private SearchAdapter.FragmentDocument toDocument(FragmentEntity entity) {
        OffsetDateTime createdAt = entity.getCreatedAt();
        return new SearchAdapter.FragmentDocument(
                entity.getId(),
                entity.getProjectId(),
                entity.getMaterialId(),
                entity.getMaterialTitle(),
                entity.getFragmentType(),
                entity.getAnchorType(),
                entity.getLocationLabel(),
                entity.getSnippet(),
                entity.getScore(),
                createdAt
        );
    }

    private String toSnippet(String contentText) {
        if (contentText == null) {
            return "";
        }
        return contentText.length() <= 120 ? contentText : contentText.substring(0, 120);
    }

    private void fillLegacyAnchorFields(FragmentEntity entity, String anchorJson, String sourceType, String fragmentType) {
        String normalizedSource = normalizeSourceType(sourceType);
        if (FragmentSourceType.PDF.name().equals(normalizedSource)) {
            entity.setAnchorType(FragmentAnchorType.PAGE_PARAGRAPH.name());
            entity.setLocationLabel("PDF passage " + entity.getSequenceNo());
        } else if (FragmentSourceType.DOCX.name().equals(normalizedSource)) {
            entity.setAnchorType(FragmentAnchorType.HEADING_PARAGRAPH.name());
            entity.setLocationLabel("DOCX passage " + entity.getSequenceNo());
        } else if (FragmentSourceType.PPTX.name().equals(normalizedSource)) {
            entity.setAnchorType(FragmentAnchorType.SLIDE_BLOCK.name());
            entity.setLocationLabel("PPT block " + entity.getSequenceNo());
        } else if (FragmentSourceType.IMAGE.name().equals(normalizedSource)) {
            entity.setAnchorType(FragmentAnchorType.OCR_BLOCK.name());
            entity.setLocationLabel("OCR block " + entity.getSequenceNo());
        } else if (FragmentSourceType.AUDIO.name().equals(normalizedSource)) {
            entity.setAnchorType(FragmentAnchorType.AUDIO_SEGMENT.name());
            entity.setLocationLabel("Audio passage " + entity.getSequenceNo());
        } else {
            entity.setAnchorType(FragmentAnchorType.VIDEO_SEGMENT.name());
            entity.setLocationLabel("Video passage " + entity.getSequenceNo());
        }

        String normalizedType = normalizeFragmentType(fragmentType);
        if (FragmentType.HEADING.name().equals(normalizedType)) {
            entity.setHeadingLevel(2);
        }

        if (anchorJson == null || anchorJson.isBlank()) {
            return;
        }
        try {
            JsonNode node = objectMapper.readTree(anchorJson);
            if (node.has("page")) {
                entity.setPageNumber(node.get("page").asInt());
            } else if (node.has("pageIndex")) {
                entity.setPageNumber(node.get("pageIndex").asInt());
            }
            if (node.has("paragraph")) {
                entity.setParagraphIndex(node.get("paragraph").asInt());
            }
            if (node.has("paragraphIndex")) {
                entity.setParagraphIndex(node.get("paragraphIndex").asInt());
            }
            if (node.has("slide")) {
                entity.setSlideNumber(node.get("slide").asInt());
            }
            if (node.has("block")) {
                entity.setBlockIndex(node.get("block").asInt());
            }
            if (node.has("blockIndex")) {
                entity.setBlockIndex(node.get("blockIndex").asInt());
            }
            if (node.has("headingLevel")) {
                entity.setHeadingLevel(node.get("headingLevel").asInt());
            }
            if (node.has("startMs")) {
                entity.setTimestampStartMs(node.get("startMs").asLong());
            }
            if (node.has("endMs")) {
                entity.setTimestampEndMs(node.get("endMs").asLong());
            }
        } catch (Exception ignored) {
            // keep legacy anchor fields as defaults when anchorJson is invalid
        }
    }

    private String normalizeSourceType(String sourceType) {
        if (sourceType == null || sourceType.isBlank()) {
            return FragmentSourceType.PDF.name();
        }
        try {
            return FragmentSourceType.valueOf(sourceType).name();
        } catch (IllegalArgumentException ex) {
            return FragmentSourceType.PDF.name();
        }
    }

    private String normalizeFragmentType(String fragmentType) {
        if (fragmentType == null || fragmentType.isBlank()) {
            return FragmentType.PARAGRAPH.name();
        }
        try {
            return FragmentType.valueOf(fragmentType).name();
        } catch (IllegalArgumentException ex) {
            return FragmentType.PARAGRAPH.name();
        }
    }
}
