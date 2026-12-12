package com.teachingagent.material;

import com.teachingagent.common.error.ErrorCode;
import com.teachingagent.common.exception.AppException;
import com.teachingagent.infra.adapter.ObjectStorageAdapter;
import com.teachingagent.infra.adapter.TikaAdapter;
import com.teachingagent.infra.time.TimeProvider;
import com.teachingagent.material.dto.MaterialCreateRequest;
import com.teachingagent.material.dto.MaterialUpdateRequest;
import com.teachingagent.material.entity.MaterialEntity;
import com.teachingagent.material.repository.MaterialRepository;
import com.teachingagent.material.repository.MaterialUploadRecordRepository;
import com.teachingagent.material.service.MaterialService;
import com.teachingagent.project.service.ProjectService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockMultipartFile;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class MaterialServiceTest {

    @Mock
    private MaterialRepository materialRepository;
    @Mock
    private MaterialUploadRecordRepository uploadRecordRepository;
    @Mock
    private ProjectService projectService;
    @Mock
    private ObjectStorageAdapter objectStorageAdapter;
    @Mock
    private TikaAdapter tikaAdapter;
    @Mock
    private TimeProvider timeProvider;

    @InjectMocks
    private MaterialService materialService;

    @Test
    void shouldRejectUnsupportedSourceType() {
        MaterialCreateRequest request = new MaterialCreateRequest(
                new MockMultipartFile("file", "a.pdf", "application/pdf", "x".getBytes()),
                "标题", null, "zh-CN", null, null, "OSS_DIRECT"
                , null
        );

        assertThatThrownBy(() -> materialService.create("proj_1", request))
                .isInstanceOf(AppException.class)
                .extracting(ex -> ((AppException) ex).getErrorCode())
                .isEqualTo(ErrorCode.VALIDATION_ERROR);
    }

    @Test
    void shouldRejectEmptyMaterialPatch() {
        when(materialRepository.findById("mat_1")).thenReturn(Optional.of(new MaterialEntity()));
        assertThatThrownBy(() -> materialService.update("mat_1", new MaterialUpdateRequest(null, null, null, null, null)))
                .isInstanceOf(AppException.class)
                .extracting(ex -> ((AppException) ex).getErrorCode())
                .isEqualTo(ErrorCode.VALIDATION_ERROR);
    }
}
