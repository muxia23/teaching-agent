package com.teachingagent;

import com.teachingagent.infra.adapter.ParseEngineAdapter;
import com.teachingagent.infra.adapter.ParseRouterEngineAdapter;
import com.teachingagent.infra.adapter.OcrAdapter;
import com.teachingagent.infra.adapter.OcrParseEngineAdapter;
import com.teachingagent.infra.adapter.PaddleOcrAdapter;
import com.teachingagent.infra.adapter.FfmpegAdapter;
import com.teachingagent.infra.adapter.PdfPageExtractorAdapter;
import com.teachingagent.infra.adapter.PoiParseEngineAdapter;
import com.teachingagent.infra.adapter.SystemFfmpegAdapter;
import com.teachingagent.infra.adapter.TikaAdapter;
import com.teachingagent.infra.adapter.TikaObjectStorageAdapter;
import com.teachingagent.infra.adapter.TikaParseEngineAdapter;
import com.teachingagent.infra.adapter.ScannedPdfParseEngineAdapter;
import com.teachingagent.infra.adapter.StubPdfPageExtractorAdapter;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(properties = {
        "app.providers.object-storage=stub",
        "app.providers.search=stub",
        "app.providers.parse-engine=router"
})
class ProviderRouterModeIntegrationTest {

    @Autowired
    private ParseEngineAdapter parseEngineAdapter;
    @Autowired
    private TikaParseEngineAdapter tikaParseEngineAdapter;
    @Autowired
    private PoiParseEngineAdapter poiParseEngineAdapter;
    @Autowired
    private OcrParseEngineAdapter ocrParseEngineAdapter;
    @Autowired
    private ScannedPdfParseEngineAdapter scannedPdfParseEngineAdapter;
    @Autowired
    private OcrAdapter ocrAdapter;
    @Autowired
    private TikaAdapter tikaAdapter;
    @Autowired
    private PdfPageExtractorAdapter pdfPageExtractorAdapter;
    @Autowired
    private FfmpegAdapter ffmpegAdapter;

    @Test
    void shouldWireRouterAsPrimaryParseEngine() {
        assertThat(parseEngineAdapter).isInstanceOf(ParseRouterEngineAdapter.class);
        assertThat(tikaParseEngineAdapter).isNotNull();
        assertThat(poiParseEngineAdapter).isNotNull();
        assertThat(ocrParseEngineAdapter).isNotNull();
        assertThat(scannedPdfParseEngineAdapter).isNotNull();
        assertThat(ocrAdapter).isInstanceOf(PaddleOcrAdapter.class);
        assertThat(tikaAdapter).isInstanceOf(TikaObjectStorageAdapter.class);
        assertThat(pdfPageExtractorAdapter).isInstanceOf(StubPdfPageExtractorAdapter.class);
        assertThat(ffmpegAdapter).isInstanceOf(SystemFfmpegAdapter.class);
    }
}
