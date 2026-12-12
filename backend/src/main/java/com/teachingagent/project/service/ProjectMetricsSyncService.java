package com.teachingagent.project.service;

import com.teachingagent.fragment.repository.FragmentRepository;
import com.teachingagent.infra.time.TimeProvider;
import com.teachingagent.material.enums.MaterialParseStatus;
import com.teachingagent.material.repository.MaterialRepository;
import com.teachingagent.parse.repository.ParseJobRepository;
import org.springframework.stereotype.Service;

@Service
public class ProjectMetricsSyncService {

    private final ProjectService projectService;
    private final MaterialRepository materialRepository;
    private final ParseJobRepository parseJobRepository;
    private final FragmentRepository fragmentRepository;
    private final TimeProvider timeProvider;

    public ProjectMetricsSyncService(ProjectService projectService,
                                     MaterialRepository materialRepository,
                                     ParseJobRepository parseJobRepository,
                                     FragmentRepository fragmentRepository,
                                     TimeProvider timeProvider) {
        this.projectService = projectService;
        this.materialRepository = materialRepository;
        this.parseJobRepository = parseJobRepository;
        this.fragmentRepository = fragmentRepository;
        this.timeProvider = timeProvider;
    }

    public void refresh(String projectId) {
        if (projectId == null || projectId.isBlank()) {
            return;
        }
        projectService.updateContentMetrics(
                projectId,
                safeToInt(materialRepository.countByProject(projectId, null, null, null)),
                safeToInt(materialRepository.countByProject(projectId, null, null, MaterialParseStatus.PARSED.name())),
                safeToInt(fragmentRepository.count(projectId, null, null, null, null, null)),
                safeToInt(parseJobRepository.count(projectId, null, null)),
                timeProvider.now()
        );
    }

    private int safeToInt(long value) {
        return value > Integer.MAX_VALUE ? Integer.MAX_VALUE : (int) Math.max(value, 0);
    }
}
