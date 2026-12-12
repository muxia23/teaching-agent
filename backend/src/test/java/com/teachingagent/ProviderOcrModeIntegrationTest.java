package com.teachingagent;

import com.teachingagent.infra.adapter.OcrAdapter;
import com.teachingagent.infra.adapter.OcrParseEngineAdapter;
import com.teachingagent.infra.adapter.PaddleOcrAdapter;
import com.teachingagent.infra.adapter.ParseEngineAdapter;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(properties = {
        "app.providers.object-storage=stub",
        "app.providers.search=stub",
        "app.providers.parse-engine=ocr"
})
class ProviderOcrModeIntegrationTest {

    @Autowired
    private ParseEngineAdapter parseEngineAdapter;
    @Autowired
    private OcrAdapter ocrAdapter;

    @Test
    void shouldWireOcrProviderIndependently() {
        assertThat(parseEngineAdapter).isInstanceOf(OcrParseEngineAdapter.class);
        assertThat(ocrAdapter).isInstanceOf(PaddleOcrAdapter.class);
    }
}
