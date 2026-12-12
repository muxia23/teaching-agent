package com.teachingagent;

import com.teachingagent.auth.email.StubEmailSender;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class EmailAuthAndSharedProjectIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private StubEmailSender stubEmailSender;

    private static final Pattern VERIFICATION_CODE_PATTERN = Pattern.compile("(\\d{6})");

    @Test
    void shouldRegisterAndLoginWithEmail() throws Exception {
        String email = uniqueEmail("register");
        String verificationCode = sendRegisterCode(email);

        MvcResult registered = mockMvc.perform(post("/users/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "email":"%s",
                                  "password":"Viewer123!",
                                  "name":"共享查看者",
                                  "verificationCode":"%s"
                                }
                                """.formatted(email, verificationCode)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.accessToken").exists())
                .andExpect(jsonPath("$.data.user.name").value("共享查看者"))
                .andReturn();

        String accessToken = objectMapper.readTree(registered.getResponse().getContentAsString())
                .path("data").path("accessToken").asText();

        mockMvc.perform(get("/users/me")
                        .header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.email").value(email))
                .andExpect(jsonPath("$.data.username").value(email))
                .andExpect(jsonPath("$.data.name").value("共享查看者"));

        mockMvc.perform(post("/sessions")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "email":"%s",
                                  "password":"Viewer123!"
                                }
                                """.formatted(email)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.accessToken").exists())
                .andExpect(jsonPath("$.data.refreshToken").exists());

        mockMvc.perform(post("/users/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "email":"%s",
                                  "password":"Viewer123!",
                                  "name":"重复注册",
                                  "verificationCode":"%s"
                                }
                                """.formatted(email, verificationCode)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(40901));
    }

    @Test
    void shouldRejectRegisterWhenVerificationCodeInvalid() throws Exception {
        String email = uniqueEmail("invalid-code");
        sendRegisterCode(email);

        mockMvc.perform(post("/users/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "email":"%s",
                                  "password":"Viewer123!",
                                  "name":"共享查看者",
                                  "verificationCode":"999999"
                                }
                                """.formatted(email)))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value(42201))
                .andExpect(jsonPath("$.message").value("验证码错误或已过期"));
    }

    @Test
    void shouldRateLimitVerificationCodeResend() throws Exception {
        String email = uniqueEmail("resend-limit");
        sendRegisterCode(email);

        mockMvc.perform(post("/users/register/email-verification-codes")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "email":"%s"
                                }
                                """.formatted(email)))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value(42901))
                .andExpect(jsonPath("$.message").value("验证码发送过于频繁，请稍后再试"));
    }

    private String sendRegisterCode(String email) throws Exception {
        mockMvc.perform(post("/users/register/email-verification-codes")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "email":"%s"
                                }
                                """.formatted(email)))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.data.email").value(email))
                .andExpect(jsonPath("$.data.scene").value("REGISTER"));

        StubEmailSender.Delivery delivery = stubEmailSender.latestDelivery(email).orElseThrow();
        Matcher matcher = VERIFICATION_CODE_PATTERN.matcher(delivery.text());
        assertThat(matcher.find()).isTrue();
        return matcher.group(1);
    }

    private String uniqueEmail(String prefix) {
        return prefix + "-" + UUID.randomUUID().toString().replace("-", "").substring(0, 8) + "@example.com";
    }
}
