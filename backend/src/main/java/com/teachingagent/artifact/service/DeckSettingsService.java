package com.teachingagent.artifact.service;

import com.teachingagent.artifact.dto.DeckSettingsVO;
import com.teachingagent.artifact.repository.DeckSettingsMapper;
import com.teachingagent.auth.security.CurrentUser;
import com.teachingagent.auth.security.CurrentUserContext;
import com.teachingagent.common.error.ErrorCode;
import com.teachingagent.common.exception.AppException;
import com.teachingagent.infra.time.TimeProvider;
import com.teachingagent.project.service.ProjectService;
import org.springframework.stereotype.Service;

/** Per teacher and lesson: whether every slide change is saved as a version straight away (off by default). */
@Service
public class DeckSettingsService {

    private final DeckSettingsMapper mapper;
    private final ProjectService projectService;
    private final TimeProvider timeProvider;

    public DeckSettingsService(DeckSettingsMapper mapper, ProjectService projectService, TimeProvider timeProvider) {
        this.mapper = mapper;
        this.projectService = projectService;
        this.timeProvider = timeProvider;
    }

    public DeckSettingsVO get(String projectId) {
        projectService.requireReadableProject(projectId);
        Boolean autoSave = mapper.findAutoSave(projectId, userId());
        return new DeckSettingsVO(Boolean.TRUE.equals(autoSave));
    }

    public DeckSettingsVO save(String projectId, DeckSettingsVO settings) {
        projectService.requireReadableProject(projectId);
        String userId = userId();
        boolean autoSave = Boolean.TRUE.equals(settings.autoSave());
        if (mapper.update(projectId, userId, autoSave, timeProvider.now()) == 0) {
            mapper.insert(projectId, userId, autoSave, timeProvider.now());
        }
        return new DeckSettingsVO(autoSave);
    }

    private static String userId() {
        CurrentUser user = CurrentUserContext.get();
        if (user == null || user.id() == null) {
            throw new AppException(ErrorCode.UNAUTHORIZED);
        }
        return user.id();
    }
}
