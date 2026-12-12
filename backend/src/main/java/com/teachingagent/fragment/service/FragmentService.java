package com.teachingagent.fragment.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.teachingagent.common.error.ErrorCode;
import com.teachingagent.common.exception.AppException;
import com.teachingagent.common.pagination.PageInfo;
import com.teachingagent.common.pagination.PageResult;
import com.teachingagent.common.util.TagCodec;
import com.teachingagent.fragment.dto.FragmentAnchorVO;
import com.teachingagent.fragment.dto.FragmentDetailVO;
import com.teachingagent.fragment.dto.FragmentMetadataVO;
import com.teachingagent.fragment.dto.FragmentSummaryVO;
import com.teachingagent.fragment.entity.FragmentEntity;
import com.teachingagent.fragment.enums.FragmentAnchorType;
import com.teachingagent.fragment.enums.FragmentType;
import com.teachingagent.fragment.repository.FragmentRepository;
import com.teachingagent.infra.adapter.ElasticsearchSearchAdapter;
import com.teachingagent.infra.adapter.SearchAdapter;
import com.teachingagent.project.service.ProjectService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

@Service
public class FragmentService {

    private static final Logger log = LoggerFactory.getLogger(FragmentService.class);

    private final FragmentRepository fragmentRepository;
    private final ProjectService projectService;
    private final SearchAdapter searchAdapter;
    private final ObjectMapper objectMapper;

    public FragmentService(FragmentRepository fragmentRepository,
                           ProjectService projectService,
                           SearchAdapter searchAdapter,
                           ObjectMapper objectMapper) {
        this.fragmentRepository = fragmentRepository;
        this.projectService = projectService;
        this.searchAdapter = searchAdapter;
        this.objectMapper = objectMapper;
    }

    public PageResult<FragmentSummaryVO> searchByProject(String projectId,
                                                         int page,
                                                         int pageSize,
                                                         String sortDirection,
                                                         String keyword,
                                                         String materialId,
                                                         String fragmentType,
                                                         String anchorType) {
        requireAccessibleProject(projectId);
        validateFragmentType(fragmentType);
        validateAnchorType(anchorType);
        String sort = normalizeSortDirection(sortDirection);

        if (shouldUseElasticsearchSearch()) {
            try {
                int limit = Math.max(page * pageSize, pageSize);
                List<SearchAdapter.FragmentDocument> searchResults = searchAdapter.searchFragments(
                        projectId, keyword, materialId, fragmentType, anchorType, sort, limit);
                return buildSearchResultFromIndex(searchResults, page, pageSize);
            } catch (RuntimeException ex) {
                log.warn("Elasticsearch query failed, falling back to MySQL for project {}", projectId, ex);
            }
        }

        List<FragmentEntity> entities = fragmentRepository.list(projectId, keyword, materialId, null, fragmentType, anchorType, sort, page, pageSize);
        long total = fragmentRepository.count(projectId, keyword, materialId, null, fragmentType, anchorType);
        return new PageResult<>(entities.stream().map(this::toSummary).toList(), PageInfo.of(page, pageSize, total));
    }

    public FragmentDetailVO get(String fragmentId) {
        FragmentEntity entity = fragmentRepository.findById(fragmentId)
                .orElseThrow(() -> new AppException(ErrorCode.FRAGMENT_NOT_FOUND));
        requireAccessibleProject(entity.getProjectId());
        return toDetail(entity);
    }

    private PageResult<FragmentSummaryVO> buildSearchResultFromIndex(List<SearchAdapter.FragmentDocument> searchResults,
                                                                     int page,
                                                                     int pageSize) {
        if (searchResults == null || searchResults.isEmpty()) {
            return new PageResult<>(List.of(), PageInfo.of(page, pageSize, 0));
        }

        List<String> orderedIds = searchResults.stream()
                .map(SearchAdapter.FragmentDocument::id)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        Map<String, SearchAdapter.FragmentDocument> documentsById = searchResults.stream()
                .filter(document -> document.id() != null)
                .collect(LinkedHashMap::new, (map, document) -> map.putIfAbsent(document.id(), document), LinkedHashMap::putAll);

        Map<String, FragmentEntity> entitiesById = fragmentRepository.findByIds(orderedIds).stream()
                .collect(java.util.stream.Collectors.toMap(FragmentEntity::getId, entity -> entity, (left, right) -> left));

        List<FragmentSummaryVO> items = orderedIds.stream()
                .map(entitiesById::get)
                .filter(Objects::nonNull)
                .map(entity -> toSummary(entity, documentsById.get(entity.getId())))
                .toList();

        long total = items.size();
        int fromIndex = Math.max((page - 1) * pageSize, 0);
        if (fromIndex >= items.size()) {
            return new PageResult<>(List.of(), PageInfo.of(page, pageSize, total));
        }
        int toIndex = Math.min(fromIndex + pageSize, items.size());
        return new PageResult<>(items.subList(fromIndex, toIndex), PageInfo.of(page, pageSize, total));
    }

    private FragmentSummaryVO toSummary(FragmentEntity entity) {
        return toSummary(entity, null);
    }

    private FragmentSummaryVO toSummary(FragmentEntity entity, SearchAdapter.FragmentDocument searchDocument) {
        return new FragmentSummaryVO(
                entity.getId(),
                entity.getProjectId(),
                entity.getMaterialId(),
                entity.getParseJobId(),
                entity.getSourceType(),
                entity.getSequenceNo(),
                entity.getMaterialTitle(),
                entity.getFragmentType(),
                toAnchor(entity),
                entity.getAnchorJson(),
                searchDocument != null && searchDocument.snippet() != null ? searchDocument.snippet() : entity.getSnippet(),
                searchDocument != null && searchDocument.score() != null ? searchDocument.score() : entity.getScore(),
                searchDocument != null && searchDocument.createdAt() != null ? searchDocument.createdAt() : entity.getCreatedAt(),
                entity.getUpdatedAt()
        );
    }

    private FragmentDetailVO toDetail(FragmentEntity entity) {
        return new FragmentDetailVO(
                entity.getId(),
                entity.getProjectId(),
                entity.getMaterialId(),
                entity.getParseJobId(),
                entity.getSourceType(),
                entity.getSequenceNo(),
                entity.getMaterialTitle(),
                entity.getFragmentType(),
                toAnchor(entity),
                entity.getAnchorJson(),
                entity.getSnippet(),
                entity.getScore(),
                entity.getCreatedAt(),
                entity.getUpdatedAt(),
                entity.getContentText(),
                entity.getContentSummary(),
                entity.getTokenCount(),
                TagCodec.decode(entity.getKeywords()),
                new FragmentMetadataVO(entity.getSpeaker(), entity.getOcrConfidence(), entity.getMetadataLanguage())
        );
    }

    private FragmentAnchorVO toAnchor(FragmentEntity entity) {
        if (entity.getAnchorJson() != null && !entity.getAnchorJson().isBlank()) {
            try {
                JsonNode node = objectMapper.readTree(entity.getAnchorJson());
                Integer pageNumber = node.has("page") ? node.get("page").asInt() : entity.getPageNumber();
                Integer paragraphIndex = node.has("paragraph") ? node.get("paragraph").asInt() : entity.getParagraphIndex();
                Integer slideNumber = node.has("slide") ? node.get("slide").asInt() : entity.getSlideNumber();
                Integer blockIndex = node.has("block") ? node.get("block").asInt() : entity.getBlockIndex();
                Long startMs = node.has("startMs") ? node.get("startMs").asLong() : entity.getTimestampStartMs();
                Long endMs = node.has("endMs") ? node.get("endMs").asLong() : entity.getTimestampEndMs();
                Integer headingLevel = node.has("headingLevel") ? node.get("headingLevel").asInt() : entity.getHeadingLevel();
                List<String> headingPath = headingLevel == null ? List.of() : List.of("H" + headingLevel);
                return new FragmentAnchorVO(
                        entity.getAnchorType(),
                        entity.getLocationLabel(),
                        pageNumber,
                        slideNumber,
                        headingPath,
                        paragraphIndex,
                        blockIndex,
                        startMs,
                        endMs
                );
            } catch (Exception ignored) {
                // fall through to legacy fields
            }
        }

        List<String> headingPath = entity.getHeadingLevel() == null ? List.of() : List.of("H" + entity.getHeadingLevel());
        return new FragmentAnchorVO(
                entity.getAnchorType(),
                entity.getLocationLabel(),
                entity.getPageNumber(),
                entity.getSlideNumber(),
                headingPath,
                entity.getParagraphIndex(),
                entity.getBlockIndex(),
                entity.getTimestampStartMs(),
                entity.getTimestampEndMs()
        );
    }

    private void validateFragmentType(String fragmentType) {
        if (fragmentType == null || fragmentType.isBlank()) {
            return;
        }
        try {
            FragmentType.valueOf(fragmentType);
        } catch (IllegalArgumentException ex) {
            throw new AppException(ErrorCode.VALIDATION_ERROR, "fragmentType 取值非法: " + fragmentType);
        }
    }

    private void validateAnchorType(String anchorType) {
        if (anchorType == null || anchorType.isBlank()) {
            return;
        }
        try {
            FragmentAnchorType.valueOf(anchorType);
        } catch (IllegalArgumentException ex) {
            throw new AppException(ErrorCode.VALIDATION_ERROR, "anchorType 取值非法: " + anchorType);
        }
    }

    private String normalizeSortDirection(String sortDirection) {
        if ("ASC".equalsIgnoreCase(sortDirection)) {
            return "ASC";
        }
        if ("DESC".equalsIgnoreCase(sortDirection) || sortDirection == null || sortDirection.isBlank()) {
            return "DESC";
        }
        throw new AppException(ErrorCode.VALIDATION_ERROR, "sortDirection 仅支持 ASC 或 DESC");
    }

    private boolean shouldUseElasticsearchSearch() {
        return searchAdapter instanceof ElasticsearchSearchAdapter && searchAdapter.isHealthy();
    }

    private void requireAccessibleProject(String projectId) {
        projectService.requireReadableProject(projectId);
    }
}
