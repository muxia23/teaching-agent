package com.teachingagent;

import com.teachingagent.infra.adapter.FunAsrAdapter;
import com.teachingagent.infra.adapter.MockObjectStorageAdapter;
import com.teachingagent.infra.adapter.ObjectStorageAdapter;
import com.teachingagent.infra.adapter.StubFunAsrAdapter;
import com.teachingagent.infra.adapter.SearchAdapter;
import com.teachingagent.infra.adapter.StubSearchAdapter;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
class ProviderStubModeIntegrationTest {

    @Autowired
    private ObjectStorageAdapter objectStorageAdapter;

    @Autowired
    private SearchAdapter searchAdapter;
    @Autowired
    private FunAsrAdapter funAsrAdapter;

    @Test
    void shouldWireStubProvidersByDefault() {
        assertThat(objectStorageAdapter).isInstanceOf(MockObjectStorageAdapter.class);
        assertThat(searchAdapter).isInstanceOf(StubSearchAdapter.class);
        assertThat(funAsrAdapter).isInstanceOf(StubFunAsrAdapter.class);
        assertThat(objectStorageAdapter.isHealthy()).isTrue();
        assertThat(searchAdapter.isHealthy()).isTrue();
    }
}
