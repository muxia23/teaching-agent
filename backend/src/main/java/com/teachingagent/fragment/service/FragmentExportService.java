package com.teachingagent.fragment.service;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.teachingagent.common.error.ErrorCode;
import com.teachingagent.common.exception.AppException;
import com.teachingagent.fragment.dto.FragmentExportRequest;
import com.teachingagent.fragment.dto.FragmentExportVO;
import com.teachingagent.fragment.entity.FragmentEntity;
import com.teachingagent.fragment.repository.FragmentExportMapper;
import com.teachingagent.infra.adapter.ObjectStorageAdapter;
import com.teachingagent.infra.time.TimeProvider;
import com.teachingagent.project.service.ProjectService;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
public class FragmentExportService {

    private static final int ACCESS_LINK_EXPIRE_SECONDS = 6 * 60 * 60;
    private static final String DEFAULT_FILE_NAME = "fragments-export";

    private final FragmentExportMapper fragmentExportMapper;
    private final ProjectService projectService;
    private final ObjectStorageAdapter objectStorageAdapter;
    private final ObjectMapper objectMapper;
    private final TimeProvider timeProvider;

    public FragmentExportService(FragmentExportMapper fragmentExportMapper,
                                 ProjectService projectService,
                                 ObjectStorageAdapter objectStorageAdapter,
                                 ObjectMapper objectMapper,
                                 TimeProvider timeProvider) {
        this.fragmentExportMapper = fragmentExportMapper;
        this.projectService = projectService;
        this.objectStorageAdapter = objectStorageAdapter;
        this.objectMapper = objectMapper;
        this.timeProvider = timeProvider;
    }

    public FragmentExportVO export(String projectId, FragmentExportRequest request) {
        requireAccessibleProject(projectId);

        String format = request.normalizedFormat();
        List<FragmentEntity> fragments = fragmentExportMapper.listForExport(
                projectId,
                normalizeIds(request.materialIds()),
                normalizeIds(request.fragmentIds())
        ).stream().sorted(exportOrder()).toList();
        if (fragments.isEmpty()) {
            throw new AppException(ErrorCode.NO_FRAGMENTS_FOUND);
        }

        OffsetDateTime exportedAt = timeProvider.now();
        ExportedContent exportedContent = buildExportedContent(projectId, fragments, request.includeMetadataOrDefault(), format, exportedAt);
        String resolvedFileName = buildFileName(request.fileName(), format);
        String exportId = "exp_" + UUID.randomUUID().toString().replace("-", "");
        String storageKey = "projects/" + projectId + "/exports/" + exportId + "/" + resolvedFileName;

        try {
            ObjectStorageAdapter.StoredObject storedObject = objectStorageAdapter.upload(
                    storageKey,
                    exportedContent.content(),
                    exportedContent.mimeType()
            );
            ObjectStorageAdapter.SignedAccessLink link = objectStorageAdapter.signGetLink(
                    storedObject.storagePath(),
                    ACCESS_LINK_EXPIRE_SECONDS
            );
            return new FragmentExportVO(
                    resolvedFileName,
                    exportedContent.mimeType(),
                    exportedContent.content().length,
                    storageKey,
                    link.url(),
                    link.expiresAt()
            );
        } catch (RuntimeException ex) {
            throw new AppException(ErrorCode.EXPORT_STORAGE_FAILED, "导出文件存储失败: " + ex.getMessage());
        }
    }

    private ExportedContent buildExportedContent(String projectId,
                                                 List<FragmentEntity> fragments,
                                                 boolean includeMetadata,
                                                 String format,
                                                 OffsetDateTime exportedAt) {
        return switch (format) {
            case "txt" -> new ExportedContent(renderTxt(fragments).getBytes(StandardCharsets.UTF_8), "text/plain");
            case "json" -> new ExportedContent(renderJson(projectId, fragments, includeMetadata, exportedAt), "application/json");
            default -> throw new AppException(ErrorCode.VALIDATION_ERROR, "format 仅支持 txt 或 json");
        };
    }

    private byte[] renderJson(String projectId,
                              List<FragmentEntity> fragments,
                              boolean includeMetadata,
                              OffsetDateTime exportedAt) {
        JsonExportPayload payload = new JsonExportPayload(
                projectId,
                exportedAt,
                fragments.size(),
                includeMetadata ? buildMaterialSummaries(fragments) : null,
                fragments.stream().map(fragment -> toJsonFragment(fragment, includeMetadata)).toList()
        );
        try {
            return objectMapper.writerWithDefaultPrettyPrinter().writeValueAsBytes(payload);
        } catch (JsonProcessingException ex) {
            throw new AppException(ErrorCode.INTERNAL_ERROR, "导出 JSON 序列化失败");
        }
    }

    private String renderTxt(List<FragmentEntity> fragments) {
        StringBuilder builder = new StringBuilder();
        Map<String, List<FragmentEntity>> grouped = fragments.stream().collect(Collectors.groupingBy(
                fragment -> safe(fragment.getMaterialId()),
                LinkedHashMap::new,
                Collectors.toList()
        ));

        for (List<FragmentEntity> materialFragments : grouped.values()) {
            FragmentEntity first = materialFragments.get(0);
            builder.append("===== 来源资料 =====\n");
            builder.append("资料名称: ").append(safe(first.getMaterialTitle())).append('\n');
            builder.append("文件类型: ").append(safe(first.getSourceType())).append('\n');
            builder.append("解析片段数: ").append(materialFragments.size()).append("\n\n");
            builder.append("===== 内容片段 =====\n\n");
            for (FragmentEntity fragment : materialFragments) {
                builder.append("[片段 ")
                        .append(fragment.getSequenceNo() == null ? "?" : fragment.getSequenceNo())
                        .append("] ")
                        .append(safe(fragment.getFragmentType()))
                        .append('\n');
                builder.append(safeText(fragment.getContentText())).append("\n\n");
            }
        }

        return builder.toString().trim() + "\n";
    }

    private List<MaterialSummary> buildMaterialSummaries(List<FragmentEntity> fragments) {
        Map<String, MaterialSummaryAccumulator> summaries = new LinkedHashMap<>();
        for (FragmentEntity fragment : fragments) {
            summaries.computeIfAbsent(
                    safe(fragment.getMaterialId()),
                    ignored -> new MaterialSummaryAccumulator(fragment.getMaterialId(), fragment.getMaterialTitle(), fragment.getSourceType())
            ).increment();
        }
        return summaries.values().stream().map(MaterialSummaryAccumulator::toSummary).toList();
    }

    private JsonFragment toJsonFragment(FragmentEntity fragment, boolean includeMetadata) {
        return new JsonFragment(
                fragment.getId(),
                fragment.getSequenceNo(),
                fragment.getSourceType(),
                fragment.getFragmentType(),
                fragment.getContentText(),
                fragment.getMaterialId(),
                fragment.getMaterialTitle(),
                includeMetadata ? buildAnchor(fragment) : null
        );
    }

    private Map<String, Object> buildAnchor(FragmentEntity fragment) {
        Map<String, Object> anchor = new LinkedHashMap<>();
        putIfNotNull(anchor, "headingLevel", fragment.getHeadingLevel());
        putIfNotNull(anchor, "paragraphIndex", fragment.getParagraphIndex());
        putIfNotNull(anchor, "pageNumber", fragment.getPageNumber());
        putIfNotNull(anchor, "slideNumber", fragment.getSlideNumber());
        putIfNotNull(anchor, "blockIndex", fragment.getBlockIndex());
        putIfNotNull(anchor, "timestampStartMs", fragment.getTimestampStartMs());
        putIfNotNull(anchor, "timestampEndMs", fragment.getTimestampEndMs());
        putIfNotNull(anchor, "locationLabel", fragment.getLocationLabel());
        putIfNotNull(anchor, "anchorType", fragment.getAnchorType());
        if (fragment.getAnchorJson() != null && !fragment.getAnchorJson().isBlank()) {
            putIfNotNull(anchor, "anchorJson", fragment.getAnchorJson());
        }
        return anchor.isEmpty() ? null : anchor;
    }

    private void putIfNotNull(Map<String, Object> values, String fieldName, Object value) {
        if (value != null) {
            values.put(fieldName, value);
        }
    }

    private Comparator<FragmentEntity> exportOrder() {
        return Comparator
                .comparing((FragmentEntity entity) -> safe(entity.getMaterialId()))
                .thenComparing(entity -> entity.getSequenceNo() == null ? Integer.MAX_VALUE : entity.getSequenceNo())
                .thenComparing(entity -> entity.getCreatedAt() == null ? OffsetDateTime.MIN : entity.getCreatedAt())
                .thenComparing(entity -> safe(entity.getId()));
    }

    private List<String> normalizeIds(List<String> ids) {
        if (ids == null) {
            return null;
        }
        List<String> normalized = ids.stream()
                .filter(id -> id != null && !id.isBlank())
                .map(String::trim)
                .distinct()
                .toList();
        return normalized.isEmpty() ? null : normalized;
    }

    private String buildFileName(String fileName, String format) {
        String baseName = fileName == null || fileName.isBlank() ? DEFAULT_FILE_NAME : fileName.trim();
        String sanitized = baseName.replaceAll("[^A-Za-z0-9._-]", "_");
        if (sanitized.isBlank()) {
            sanitized = DEFAULT_FILE_NAME;
        }
        String extension = "." + format;
        return sanitized.toLowerCase().endsWith(extension) ? sanitized : sanitized + extension;
    }

    private String safe(String value) {
        return value == null ? "" : value;
    }

    private String safeText(String value) {
        return value == null || value.isBlank() ? "" : value.trim();
    }

    private void requireAccessibleProject(String projectId) {
        projectService.requireReadableProject(projectId);
    }

    private record ExportedContent(byte[] content, String mimeType) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    private record MaterialSummary(String materialId, String materialTitle, String sourceType, int fragmentCount) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    private record JsonFragment(
            String id,
            Integer sequenceNo,
            String sourceType,
            String fragmentType,
            String contentText,
            String materialId,
            String materialTitle,
            Map<String, Object> anchor
    ) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    private record JsonExportPayload(
            String projectId,
            OffsetDateTime exportedAt,
            int totalFragments,
            List<MaterialSummary> materials,
            List<JsonFragment> fragments
    ) {
    }

    private static final class MaterialSummaryAccumulator {
        private final String materialId;
        private final String materialTitle;
        private final String sourceType;
        private int fragmentCount;

        private MaterialSummaryAccumulator(String materialId, String materialTitle, String sourceType) {
            this.materialId = materialId;
            this.materialTitle = materialTitle;
            this.sourceType = sourceType;
        }

        private void increment() {
            fragmentCount++;
        }

        private MaterialSummary toSummary() {
            return new MaterialSummary(materialId, materialTitle, sourceType, fragmentCount);
        }
    }
}
