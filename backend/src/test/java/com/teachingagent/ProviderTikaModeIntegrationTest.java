package com.teachingagent;

import com.teachingagent.infra.adapter.ParseEngineAdapter;
import com.teachingagent.infra.adapter.TikaAdapter;
import com.teachingagent.infra.adapter.TikaObjectStorageAdapter;
import com.teachingagent.infra.adapter.TikaParseEngineAdapter;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(properties = {
        "app.providers.object-storage=stub",
        "app.providers.search=stub",
        "app.providers.parse-engine=tika"
})
class ProviderTikaModeIntegrationTest {

    @Autowired
    private ParseEngineAdapter parseEngineAdapter;
    @Autowired
    private TikaAdapter tikaAdapter;

    @Test
    void shouldWireTikaProviderIndependently() {
        assertThat(parseEngineAdapter).isInstanceOf(TikaParseEngineAdapter.class);
        assertThat(tikaAdapter).isInstanceOf(TikaObjectStorageAdapter.class);
    }
}
