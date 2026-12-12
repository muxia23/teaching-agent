package com.teachingagent;

import com.teachingagent.infra.adapter.MockObjectStorageAdapter;
import com.teachingagent.infra.adapter.ObjectStorageAdapter;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.nio.charset.StandardCharsets;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "app.providers.object-storage=stub"
})
@AutoConfigureMockMvc
class MockObjectStorageAccessIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private MockObjectStorageAdapter mockObjectStorageAdapter;

    @Test
    void shouldAllowSameOriginIframePreviewForMockStorageAccess() throws Exception {
        byte[] content = "<!doctype html><html><body>preview</body></html>".getBytes(StandardCharsets.UTF_8);
        ObjectStorageAdapter.StoredObject storedObject = mockObjectStorageAdapter.upload(
                "preview/mock-preview.html",
                content,
                MediaType.TEXT_HTML_VALUE
        );
        ObjectStorageAdapter.SignedAccessLink accessLink = mockObjectStorageAdapter.signGetLink(
                storedObject.storagePath(),
                1800
        );

        mockMvc.perform(get(accessLink.url()))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Frame-Options", "SAMEORIGIN"))
                .andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_HTML))
                .andExpect(content().bytes(content));
    }
}
