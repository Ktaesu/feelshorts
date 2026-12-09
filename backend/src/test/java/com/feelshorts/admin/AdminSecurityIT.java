package com.feelshorts.admin;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.feelshorts.TestcontainersConfiguration;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

/** 관리 기능을 켠 상태의 인증·CSRF 동작. 비밀번호는 실행할 때마다 새로 만든 테스트 전용 값이다. */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
class AdminSecurityIT {

    static final String PASSWORD = UUID.randomUUID().toString();

    @DynamicPropertySource
    static void admin(DynamicPropertyRegistry registry) {
        registry.add("feelshorts.admin.enabled", () -> "true");
        registry.add("feelshorts.admin.password", () -> PASSWORD);
    }

    @Autowired MockMvc mvc;

    @Test
    void requestWithoutCredentialsIsUnauthorized() throws Exception {
        mvc.perform(get("/admin/anything")).andExpect(status().isUnauthorized());
    }

    @Test
    void wrongPasswordIsUnauthorized() throws Exception {
        mvc.perform(get("/admin/anything").with(httpBasic("admin", PASSWORD + "x")))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void wrongUsernameIsUnauthorized() throws Exception {
        mvc.perform(get("/admin/anything").with(httpBasic("root", PASSWORD)))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void correctCredentialsPassSecurity() throws Exception {
        // 처리할 컨트롤러가 없는 경로라 404 이다. 401/403 이 아니면 보안은 통과한 것.
        mvc.perform(get("/admin/anything").with(httpBasic("admin", PASSWORD)))
                .andExpect(status().isNotFound());
    }

    @Test
    void postWithoutCsrfTokenIsForbiddenEvenWithCorrectCredentials() throws Exception {
        mvc.perform(post("/admin/anything").with(httpBasic("admin", PASSWORD)))
                .andExpect(status().isForbidden());
    }

    @Test
    void postWithCsrfTokenPassesSecurity() throws Exception {
        mvc.perform(post("/admin/anything").with(httpBasic("admin", PASSWORD)).with(csrf()))
                .andExpect(status().isNotFound());
    }

    @Test
    void adminPageNeedsLoginAndIsServedAfterwards() throws Exception {
        mvc.perform(get("/admin/")).andExpect(status().isUnauthorized());
        mvc.perform(get("/admin/").with(httpBasic("admin", PASSWORD)))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith("text/html"))
                .andExpect(content().string(containsString("Feelshorts 검수")));
    }

    @Test
    void otherPathsStayOpen() throws Exception {
        mvc.perform(get("/not-admin")).andExpect(status().isNotFound());
    }

    @Test
    void shortPasswordFailsStartupWhenEnabled() {
        assertThatThrownBy(() -> new AdminProperties(true, "admin", "a".repeat(15)))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageNotContaining("aaaa");
        assertThatThrownBy(() -> new AdminProperties(true, "admin", null))
                .isInstanceOf(IllegalStateException.class);
    }
}
