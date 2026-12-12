package com.teachingagent.generation.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.teachingagent.common.error.ErrorCode;
import com.teachingagent.common.exception.AppException;
import com.teachingagent.fragment.entity.FragmentEntity;
import com.teachingagent.fragment.repository.FragmentRepository;
import com.teachingagent.infra.adapter.ElasticsearchSearchAdapter;
import com.teachingagent.infra.adapter.SearchAdapter;
import com.teachingagent.material.entity.MaterialEntity;
import com.teachingagent.material.repository.MaterialRepository;
import com.teachingagent.project.entity.ProjectEntity;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import com.teachingagent.generation.dto.SourceSelectionResolutionResult;

@Service
public class GenerationSourceSelectionResolver {

    private static final int DEFAULT_MAX_FRAGMENTS = 20;
    static final String COURSE_LIBRARY_WARNING = "Course library passages were included.";

    private final MaterialRepository materialRepository;
    private final FragmentRepository fragmentRepository;
    private final SearchAdapter searchAdapter;
    private final CourseLibrarySearch courseLibrary;

    public GenerationSourceSelectionResolver(MaterialRepository materialRepository,
                                             FragmentRepository fragmentRepository,
                                             SearchAdapter searchAdapter,
                                             CourseLibrarySearch courseLibrary) {
        this.materialRepository = materialRepository;
        this.fragmentRepository = fragmentRepository;
        this.searchAdapter = searchAdapter;
        this.courseLibrary = courseLibrary;
    }

    public SourceSelectionResolutionResult resolve(ProjectEntity project, JsonNode sourceSelection) {
        if (sourceSelection == null || sourceSelection.isNull() || sourceSelection.isMissingNode()) {
            throw new AppException(ErrorCode.VALIDATION_ERROR, "sourceSelection 不能为空");
        }

        String mode = text(sourceSelection, "mode", "selectionMode");
        boolean uploadMode = "UPLOAD".equalsIgnoreCase(mode);
        boolean aiAutoMode = "AI_AUTO".equalsIgnoreCase(mode) || "AUTO_GENERATE".equalsIgnoreCase(mode);
        List<String> materialIds = readStringList(sourceSelection, "materialIds");
        List<String> fragmentIds = readStringList(sourceSelection, "fragmentIds");
        List<String> transcriptionSessionIds = readStringList(sourceSelection, "transcriptionSessionIds");
        List<String> transcriptSegmentIds = readStringList(sourceSelection, "transcriptSegmentIds");
        if (!transcriptionSessionIds.isEmpty() || !transcriptSegmentIds.isEmpty()) {
            throw new AppException(ErrorCode.VALIDATION_ERROR, "Transcript selection is not supported.");
        }
        String keyword = firstNonBlank(text(sourceSelection, "keyword"), text(sourceSelection, "retrievalQuery"));
        boolean includeTranscript = booleanValue(sourceSelection, "includeTranscript", false);
        boolean includeReferenceMaterial = booleanValue(sourceSelection, "includeReferenceMaterial", false);
        int maxFragments = intValue(sourceSelection, "maxFragments", DEFAULT_MAX_FRAGMENTS);
        // A lesson of a semester course also searches the course library unless the request turns it off.
        boolean useCourseLibrary = booleanValue(sourceSelection, "includeCourseLibrary", true);
        String libraryProjectId = courseLibrary.libraryProjectId(project.getId());
        Set<String> readableProjectIds = libraryProjectId == null
                ? Set.of(project.getId()) : Set.of(project.getId(), libraryProjectId);

        if ((uploadMode || aiAutoMode) && materialIds.isEmpty() && fragmentIds.isEmpty()
                && transcriptionSessionIds.isEmpty() && transcriptSegmentIds.isEmpty()
                && (keyword == null || keyword.isBlank())) {
            List<FragmentEntity> libraryPassages = useCourseLibrary && libraryProjectId != null
                    ? courseLibrary.find(project.getId(), null) : List.of();
            if (!libraryPassages.isEmpty()) {
                return new SourceSelectionResolutionResult(
                        List.of(),
                        libraryPassages,
                        List.of(),
                        List.of(),
                        List.of(),
                        libraryPassages.stream().map(FragmentEntity::getId).toList(),
                        List.of(),
                        libraryPassages.size(),
                        0,
                        List.of(COURSE_LIBRARY_WARNING),
                        uploadMode,
                        aiAutoMode,
                        false,
                        null,
                        false,
                        false,
                        null
                );
            }
            return new SourceSelectionResolutionResult(
                    List.of(),
                    List.of(),
                    List.of(),
                    List.of(),
                    List.of(),
                    List.of(),
                    List.of(),
                    0,
                    0,
                    List.of(),
                    uploadMode,
                    aiAutoMode,
                    false,
                    null,
                    false,
                    false,
                    null
            );
        }

        List<MaterialEntity> selectedMaterials = requireMaterials(readableProjectIds, materialIds);
        List<FragmentEntity> selectedFragments = resolveFragments(project.getId(), readableProjectIds, fragmentIds,
                selectedMaterials, keyword, maxFragments);
        List<String> warnings = new ArrayList<>();

        if (fragmentIds.isEmpty() && !selectedMaterials.isEmpty() && selectedFragments.isEmpty()) {
            List<String> linkedMaterialIds = selectedMaterials.stream().map(MaterialEntity::getId).toList();
            selectedFragments = linkedPassages(selectedMaterials, linkedMaterialIds, maxFragments);
            if (!selectedFragments.isEmpty()) {
                warnings.add("Linked material passages were included.");
            }
        }
        if (useCourseLibrary && libraryProjectId != null && fragmentIds.isEmpty()) {
            Map<String, FragmentEntity> merged = new LinkedHashMap<>();
            selectedFragments.forEach(fragment -> merged.put(fragment.getId(), fragment));
            int before = merged.size();
            courseLibrary.find(project.getId(), keyword)
                    .forEach(fragment -> merged.putIfAbsent(fragment.getId(), fragment));
            if (merged.size() > before) {
                selectedFragments = List.copyOf(merged.values());
                warnings.add(COURSE_LIBRARY_WARNING);
            }
        }

        if (includeReferenceMaterial) {
            selectedMaterials = mergeMaterials(selectedMaterials, materialsOfFragments(selectedFragments));
        }

        if (selectedMaterials.isEmpty() && selectedFragments.isEmpty()) {
            throw new AppException(ErrorCode.VALIDATION_ERROR, "sourceSelection 解析后无有效内容");
        }
        String searchBackend = null;
        boolean keywordRecallUsed = keyword != null && !keyword.isBlank() && fragmentIds.isEmpty();
        if (keywordRecallUsed) {
            searchBackend = searchBackendForCurrentProvider();
            if ("DB_FALLBACK".equals(searchBackend)) {
                warnings.add("fragment search fallback to DB");
            }
        }

        return new SourceSelectionResolutionResult(
                selectedMaterials,
                selectedFragments,
                List.of(),
                List.of(),
                selectedMaterials.stream().map(MaterialEntity::getId).toList(),
                selectedFragments.stream().map(FragmentEntity::getId).toList(),
                List.of(),
                selectedFragments.size(),
                0,
                warnings,
                uploadMode,
                aiAutoMode,
                keywordRecallUsed,
                keyword,
                includeTranscript,
                includeReferenceMaterial,
                searchBackend
        );
    }

    /** Passages of the selected materials, searched in each material's own project (lesson or library). */
    private List<FragmentEntity> linkedPassages(List<MaterialEntity> materials, List<String> materialIds, int limit) {
        List<FragmentEntity> result = new ArrayList<>();
        for (String projectId : materials.stream().map(MaterialEntity::getProjectId).distinct().toList()) {
            List<String> ids = materials.stream().filter(material -> projectId.equals(material.getProjectId()))
                    .map(MaterialEntity::getId).filter(materialIds::contains).toList();
            result.addAll(fragmentRepository.searchForSelection(projectId, null, ids, limit - result.size()));
            if (result.size() >= limit) {
                break;
            }
        }
        return result;
    }

    private List<MaterialEntity> requireMaterials(Set<String> projectIds, List<String> materialIds) {
        if (materialIds.isEmpty()) {
            return List.of();
        }
        List<MaterialEntity> materials = materialRepository.findByIds(materialIds);
        Map<String, MaterialEntity> byId = materials.stream()
                .filter(entity -> projectIds.contains(entity.getProjectId()))
                .collect(java.util.stream.Collectors.toMap(MaterialEntity::getId, entity -> entity, (left, right) -> left));
        List<MaterialEntity> ordered = materialIds.stream().map(byId::get).filter(Objects::nonNull).toList();
        if (ordered.size() != materialIds.size()) {
            throw new AppException(ErrorCode.MATERIAL_NOT_FOUND, "sourceSelection 中存在无效 materialId");
        }
        return ordered;
    }

    private List<FragmentEntity> resolveFragments(String projectId,
                                                  Set<String> readableProjectIds,
                                                  List<String> fragmentIds,
                                                  List<MaterialEntity> selectedMaterials,
                                                  String keyword,
                                                  int maxFragments) {
        if (!fragmentIds.isEmpty()) {
            List<FragmentEntity> fragments = fragmentRepository.findByIds(fragmentIds);
            Map<String, FragmentEntity> byId = fragments.stream()
                    .filter(entity -> readableProjectIds.contains(entity.getProjectId()))
                    .collect(java.util.stream.Collectors.toMap(FragmentEntity::getId, entity -> entity, (left, right) -> left));
            List<FragmentEntity> ordered = fragmentIds.stream().map(byId::get).filter(Objects::nonNull).toList();
            if (ordered.size() != fragmentIds.size()) {
                throw new AppException(ErrorCode.FRAGMENT_NOT_FOUND, "sourceSelection 中存在无效 fragmentId");
            }
            return ordered;
        }
        if (keyword == null || keyword.isBlank()) {
            return List.of();
        }

        List<String> materialIds = selectedMaterials.stream().map(MaterialEntity::getId).toList();
        if (searchAdapter instanceof ElasticsearchSearchAdapter && searchAdapter.isHealthy()) {
            return resolveFragmentsFromSearch(projectId, materialIds, keyword, maxFragments);
        }
        return fragmentRepository.searchForSelection(projectId, keyword, materialIds, maxFragments);
    }

    private List<FragmentEntity> resolveFragmentsFromSearch(String projectId,
                                                            List<String> materialIds,
                                                            String keyword,
                                                            int maxFragments) {
        Map<String, FragmentEntity> resolved = new LinkedHashMap<>();
        if (materialIds.isEmpty()) {
            searchAdapter.searchFragments(projectId, keyword, null, null, null, "DESC", maxFragments)
                    .stream()
                    .map(SearchAdapter.FragmentDocument::id)
                    .forEach(id -> resolved.put(id, null));
        } else {
            for (String materialId : materialIds) {
                searchAdapter.searchFragments(projectId, keyword, materialId, null, null, "DESC", maxFragments)
                        .stream()
                        .map(SearchAdapter.FragmentDocument::id)
                        .forEach(id -> {
                            if (resolved.size() < maxFragments) {
                                resolved.putIfAbsent(id, null);
                            }
                        });
                if (resolved.size() >= maxFragments) {
                    break;
                }
            }
        }
        Map<String, FragmentEntity> fragmentsById = fragmentRepository.findByIds(List.copyOf(resolved.keySet())).stream()
                .filter(fragment -> projectId.equals(fragment.getProjectId()))
                .collect(java.util.stream.Collectors.toMap(FragmentEntity::getId, fragment -> fragment, (left, right) -> left));
        return resolved.keySet().stream()
                .map(fragmentsById::get)
                .filter(Objects::nonNull)
                .toList();
    }

    private List<MaterialEntity> materialsOfFragments(List<FragmentEntity> fragments) {
        List<String> materialIds = fragments.stream().map(FragmentEntity::getMaterialId).filter(Objects::nonNull).distinct().toList();
        return materialRepository.findByIds(materialIds);
    }

    private List<MaterialEntity> mergeMaterials(List<MaterialEntity> left, List<MaterialEntity> right) {
        Map<String, MaterialEntity> merged = new LinkedHashMap<>();
        left.forEach(material -> merged.put(material.getId(), material));
        right.forEach(material -> merged.putIfAbsent(material.getId(), material));
        return List.copyOf(merged.values());
    }

    private List<String> readStringList(JsonNode sourceSelection, String field) {
        JsonNode node = sourceSelection.path(field);
        if (!node.isArray()) {
            return List.of();
        }
        List<String> values = new ArrayList<>();
        node.forEach(item -> {
            if (item != null && item.isTextual() && !item.asText().isBlank()) {
                values.add(item.asText().trim());
            }
        });
        return values.stream().distinct().toList();
    }

    private String text(JsonNode node, String... fields) {
        for (String field : fields) {
            JsonNode value = node.path(field);
            if (value.isTextual() && !value.asText().isBlank()) {
                return value.asText().trim();
            }
        }
        return null;
    }

    private String firstNonBlank(String left, String right) {
        if (left != null && !left.isBlank()) {
            return left;
        }
        return right == null || right.isBlank() ? null : right;
    }

    private boolean booleanValue(JsonNode node, String field, boolean defaultValue) {
        JsonNode value = node.path(field);
        return value.isBoolean() ? value.asBoolean() : defaultValue;
    }

    private int intValue(JsonNode node, String field, int defaultValue) {
        JsonNode value = node.path(field);
        if (!value.canConvertToInt()) {
            return defaultValue;
        }
        return Math.max(1, value.asInt());
    }

    private String searchBackendForCurrentProvider() {
        if (searchAdapter instanceof ElasticsearchSearchAdapter && searchAdapter.isHealthy()) {
            return "ELASTICSEARCH";
        }
        return "DB_FALLBACK";
    }
}
