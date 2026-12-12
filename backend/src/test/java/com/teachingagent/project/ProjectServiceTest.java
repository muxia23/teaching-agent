package com.teachingagent.project;

import com.teachingagent.auth.security.CurrentUser;
import com.teachingagent.auth.security.CurrentUserContext;
import com.teachingagent.common.error.ErrorCode;
import com.teachingagent.common.exception.AppException;
import com.teachingagent.infra.time.TimeProvider;
import com.teachingagent.project.dto.ProjectCreateRequest;
import com.teachingagent.project.dto.ProjectUpdateRequest;
import com.teachingagent.project.entity.ProjectEntity;
import com.teachingagent.project.repository.ProjectRepository;
import com.teachingagent.project.service.ProjectService;
import com.teachingagent.user.repository.UserRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ProjectServiceTest {

    @Mock
    private ProjectRepository projectRepository;
    @Mock
    private UserRepository userRepository;
    @Mock
    private TimeProvider timeProvider;

    @InjectMocks
    private ProjectService projectService;

    @BeforeEach
    void setUp() {
        CurrentUserContext.set(new CurrentUser("usr_1001", "teacher01", "TEACHER", "张老师"));
    }

    @AfterEach
    void tearDown() {
        CurrentUserContext.clear();
    }

    @Test
    void shouldThrowConflictWhenCreateDuplicatedProjectName() {
        when(projectRepository.countByOwnerAndName("usr_1001", "重复项目")).thenReturn(1L);

        assertThatThrownBy(() -> projectService.create(new ProjectCreateRequest("重复项目", "语文", null, null, null, null, null, null, null)))
                .isInstanceOf(AppException.class)
                .extracting(ex -> ((AppException) ex).getErrorCode())
                .isEqualTo(ErrorCode.STATUS_CONFLICT);
    }

    @Test
    void shouldThrowValidationErrorWhenUpdateStatusIllegal() {
        ProjectEntity project = new ProjectEntity();
        project.setId("proj_1");
        project.setOwnerId("usr_1001");
        project.setStatus("DRAFT");
        when(projectRepository.findById("proj_1")).thenReturn(java.util.Optional.of(project));

        assertThatThrownBy(() -> projectService.update("proj_1", new ProjectUpdateRequest(null, null, null, null, null, null, "INVALID", null, null, null)))
                .isInstanceOf(AppException.class)
                .extracting(ex -> ((AppException) ex).getErrorCode())
                .isEqualTo(ErrorCode.VALIDATION_ERROR);
    }
}
