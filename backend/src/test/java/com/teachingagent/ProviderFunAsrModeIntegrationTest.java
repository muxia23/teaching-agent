package com.teachingagent;

import com.teachingagent.infra.adapter.FunAsrAdapter;
import com.teachingagent.infra.adapter.FunAsrBatchAdapter;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(properties = {
        "app.asr.provider=funasr",
        "app.asr.api-key=test-api-key"
})
class ProviderFunAsrModeIntegrationTest {

    @Autowired
    private FunAsrAdapter funAsrAdapter;

    @Test
    void shouldWireFunAsrBatchAdapterWhenProviderIsFunAsr() {
        assertThat(funAsrAdapter).isInstanceOf(FunAsrBatchAdapter.class);
        assertThat(funAsrAdapter.provider()).isEqualTo("funasr");
    }
}
