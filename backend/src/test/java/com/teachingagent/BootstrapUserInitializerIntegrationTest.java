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
        "app.auth.bootstrap-user.enabled=true",
        "app.auth.bootstrap-user.username=deployadmin",
        "app.auth.bootstrap-user.password=Deploy123!",
        "app.auth.bootstrap-user.name=Deploy Admin",
        "app.auth.bootstrap-user.email=deployadmin@example.com",
        "app.auth.bootstrap-user.role=ADMIN"
})
@AutoConfigureMockMvc
class BootstrapUserInitializerIntegrationTest {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private UserRepository userRepository;

    @Test
    void shouldBootstrapDeployUserAndDisableDemoAccount() throws Exception {
        assertThat(userRepository.findByUsername("deployadmin")).isPresent();

        mockMvc.perform(post("/sessions")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"teacher01\",\"password\":\"123456\"}"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(post("/sessions")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"deployadmin@example.com\",\"password\":\"Deploy123!\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.accessToken").isString())
                .andExpect(jsonPath("$.data.user.id").isString())
                .andExpect(jsonPath("$.data.user.name").value("Deploy Admin"));
    }
}
