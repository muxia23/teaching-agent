package com.teachingagent.fragment.repository;

import com.teachingagent.fragment.entity.FragmentEntity;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public class FragmentRepository {

    private final FragmentMapper fragmentMapper;

    public FragmentRepository(FragmentMapper fragmentMapper) {
        this.fragmentMapper = fragmentMapper;
    }

    public void save(FragmentEntity entity) {
        fragmentMapper.insert(entity);
    }

    public List<FragmentEntity> list(String projectId, String keyword, String materialId, String sourceType,
                                     String fragmentType, String anchorType, String sortDirection,
                                     int page, int pageSize) {
        int offset = (page - 1) * pageSize;
        return fragmentMapper.list(projectId, keyword, materialId, sourceType, fragmentType, anchorType, sortDirection, pageSize, offset);
    }

    public long count(String projectId, String keyword, String materialId, String sourceType, String fragmentType, String anchorType) {
        return fragmentMapper.count(projectId, keyword, materialId, sourceType, fragmentType, anchorType);
    }

    public Optional<FragmentEntity> findById(String id) {
        return Optional.ofNullable(fragmentMapper.findById(id));
    }

    public void deleteByParseJobId(String parseJobId) {
        fragmentMapper.deleteByParseJobId(parseJobId);
    }

    public List<FragmentEntity> listByParseJobId(String parseJobId) {
        return fragmentMapper.listByParseJobId(parseJobId);
    }

    public long countByParseJobId(String parseJobId) {
        return fragmentMapper.countByParseJobId(parseJobId);
    }

    public List<FragmentEntity> listByMaterialIds(List<String> materialIds) {
        if (materialIds == null || materialIds.isEmpty()) {
            return List.of();
        }
        return fragmentMapper.listByMaterialIds(materialIds);
    }

    public void deleteByMaterialIds(List<String> materialIds) {
        if (materialIds == null || materialIds.isEmpty()) {
            return;
        }
        fragmentMapper.deleteByMaterialIds(materialIds);
    }

    public long countByMaterialId(String materialId) {
        return fragmentMapper.countByMaterialId(materialId);
    }

    public List<FragmentEntity> listLatestByProject(String projectId, int limit) {
        return fragmentMapper.listLatestByProject(projectId, limit);
    }

    public List<FragmentEntity> findByIds(List<String> ids) {
        if (ids == null || ids.isEmpty()) {
            return List.of();
        }
        return fragmentMapper.findByIds(ids);
    }

    public List<FragmentEntity> searchForSelection(String projectId, String keyword, List<String> materialIds, int limit) {
        return fragmentMapper.searchForSelection(projectId, keyword, materialIds, "DESC", limit);
    }

    /** Passages of a project that contain at least one of the terms; empty when there are no terms. */
    public List<FragmentEntity> searchAnyTerm(String projectId, List<String> terms, int limit) {
        if (terms.isEmpty()) {
            return List.of();
        }
        return fragmentMapper.searchAnyTerm(projectId, terms, limit);
    }
}
