package com.teachingagent;

import com.teachingagent.user.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "app.auth.demo-user.enabled=false",
        "auth.bootstrap-user.enabled=true",
        "auth.bootstrap-user.username=legacyadmin",
        "auth.bootstrap-user.password=Legacy123!",
        "auth.bootstrap-user.name=Legacy Admin",
        "auth.bootstrap-user.role=ADMIN"
})
@AutoConfigureMockMvc
class LegacyBootstrapUserInitializerIntegrationTest {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private UserRepository userRepository;

    @Test
    void shouldBootstrapUserFromLegacyAuthPrefix() throws Exception {
        assertThat(userRepository.findByUsername("legacyadmin")).isPresent();

        mockMvc.perform(post("/sessions")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"legacyadmin\",\"password\":\"Legacy123!\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.accessToken").isString())
                .andExpect(jsonPath("$.data.user.name").value("Legacy Admin"));
    }
}
