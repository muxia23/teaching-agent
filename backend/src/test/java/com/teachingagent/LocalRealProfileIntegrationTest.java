package com.teachingagent;

import com.teachingagent.ai.provider.AiProviderRouter;
import com.teachingagent.generation.renderer.CoursewareRenderer;
import com.teachingagent.generation.renderer.DeckCoursewareRenderer;
import com.teachingagent.infra.adapter.ElasticsearchSearchAdapter;
import com.teachingagent.infra.adapter.FunAsrAdapter;
import com.teachingagent.infra.adapter.ObjectStorageAdapter;
import com.teachingagent.infra.adapter.OssObjectStorageAdapter;
import com.teachingagent.infra.adapter.ParseEngineAdapter;
import com.teachingagent.infra.adapter.ParseRouterEngineAdapter;
import com.teachingagent.infra.adapter.PdfBoxPageExtractorAdapter;
import com.teachingagent.infra.adapter.PdfPageExtractorAdapter;
import com.teachingagent.infra.adapter.SearchAdapter;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(properties = {
        "spring.profiles.active=local,local-real",
        "spring.datasource.url=jdbc:h2:mem:localreal;MODE=MYSQL;DB_CLOSE_DELAY=-1;DATABASE_TO_UPPER=false",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "app.oss.endpoint=https://oss-cn-shanghai.aliyuncs.com",
        "app.oss.bucket=teaching-agent-local-real-test",
        "app.oss.access-key-id=dummy-key",
        "app.oss.access-key-secret=dummy-secret",
        "app.ai.base-url=https://example.invalid/v1",
        "app.ai.api-key=dummy-ai-key",
        "app.ai.model=MiniMax-M2.5",
        "app.asr.api-key=dummy-asr-key"
})
class LocalRealProfileIntegrationTest {

    @Autowired
    private ObjectStorageAdapter objectStorageAdapter;

    @Autowired
    private SearchAdapter searchAdapter;

    @Autowired
    private ParseEngineAdapter parseEngineAdapter;

    @Autowired
    private PdfPageExtractorAdapter pdfPageExtractorAdapter;

    @Autowired
    private AiProviderRouter aiProviderRouter;

    @Autowired
    private CoursewareRenderer coursewareRenderer;

    @Autowired
    private FunAsrAdapter funAsrAdapter;

    @Value("${app.session.store}")
    private String sessionStore;

    @Test
    void shouldWireRealProvidersForLocalRealProfile() {
        assertThat(objectStorageAdapter).isInstanceOf(OssObjectStorageAdapter.class);
        assertThat(searchAdapter).isInstanceOf(ElasticsearchSearchAdapter.class);
        assertThat(parseEngineAdapter).isInstanceOf(ParseRouterEngineAdapter.class);
        assertThat(pdfPageExtractorAdapter).isInstanceOf(PdfBoxPageExtractorAdapter.class);
        assertThat(aiProviderRouter.provider()).isEqualTo("openai-compatible");
        assertThat(coursewareRenderer).isInstanceOf(DeckCoursewareRenderer.class);
        assertThat(funAsrAdapter.provider()).isEqualTo("funasr");
        assertThat(sessionStore).isEqualTo("redis");
    }
}
