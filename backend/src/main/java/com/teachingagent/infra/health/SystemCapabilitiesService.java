package com.teachingagent.infra.health;

import com.teachingagent.common.exception.AppException;
import com.teachingagent.generation.renderer.pptmaster.PptMasterClient;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Service;

import java.util.Arrays;
import java.util.List;

@Service
public class SystemCapabilitiesService {

    private final Environment environment;
    private final PptMasterClient pptMasterClient;
    private final String objectStorageProvider;
    private final String searchProvider;
    private final String parseEngineProvider;
    private final String pdfExtractorProvider;
    private final String generationEngineProvider;
    private final String aiProvider;
    private final String coursewareRendererProvider;
    private final String sessionStore;

    public SystemCapabilitiesService(Environment environment,
                                     PptMasterClient pptMasterClient,
                                     @Value("${app.providers.object-storage:stub}") String objectStorageProvider,
                                     @Value("${app.providers.search:stub}") String searchProvider,
                                     @Value("${app.providers.parse-engine:stub}") String parseEngineProvider,
                                     @Value("${app.providers.pdf-extractor:stub}") String pdfExtractorProvider,
                                     @Value("${app.providers.generation-engine:stub}") String generationEngineProvider,
                                     @Value("${app.providers.ai:openai-compatible}") String aiProvider,
                                     @Value("${app.providers.courseware-renderer:stub}") String coursewareRendererProvider,
                                     @Value("${app.session.store:memory}") String sessionStore) {
        this.environment = environment;
        this.pptMasterClient = pptMasterClient;
        this.objectStorageProvider = objectStorageProvider;
        this.searchProvider = searchProvider;
        this.parseEngineProvider = parseEngineProvider;
        this.pdfExtractorProvider = pdfExtractorProvider;
        this.generationEngineProvider = generationEngineProvider;
        this.aiProvider = aiProvider;
        this.coursewareRendererProvider = coursewareRendererProvider;
        this.sessionStore = sessionStore;
    }

    public SystemCapabilitiesVO capabilities() {
        List<String> activeProfiles = Arrays.asList(environment.getActiveProfiles());
        return new SystemCapabilitiesVO(
                activeProfiles,
                activeProfiles.stream().anyMatch("demo"::equalsIgnoreCase),
                new ProviderModesVO(
                        objectStorageProvider,
                        searchProvider,
                        parseEngineProvider,
                        pdfExtractorProvider,
                        generationEngineProvider,
                        aiProvider,
                        coursewareRendererProvider,
                        sessionStore
                ),
                pptEnvironment()
        );
    }

    private PptEnvironmentVO pptEnvironment() {
        boolean realRendererConfigured = pptMasterClient.enabled();
        if (!realRendererConfigured) {
            return new PptEnvironmentVO("STUB", true, false, false, coursewareRendererProvider,
                    pptMasterClient.baseUrl(), null, List.of(),
                    "当前配置走 stub 课件链路，只生成纯文字 SVG 预览；若要导出可编辑 PPTX，请设置 app.providers.courseware-renderer=pptmaster 并配置 app.pptmaster.base-url / token。");
        }
        try {
            String version = pptMasterClient.healthVersion();
            return new PptEnvironmentVO("READY", false, true, true, coursewareRendererProvider,
                    pptMasterClient.baseUrl(), version, List.of(),
                    "PPT 转换服务可用，可以导出可编辑 COURSEWARE_PPTX。");
        } catch (AppException ex) {
            return new PptEnvironmentVO("MISSING_DEPENDENCIES", false, true, false, coursewareRendererProvider,
                    pptMasterClient.baseUrl(), null, List.of("pptmaster-service"),
                    ex.getMessage());
        }
    }
}
