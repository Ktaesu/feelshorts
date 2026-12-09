package com.feelshorts.admin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.feelshorts.TestcontainersConfiguration;
import com.feelshorts.video.Video;
import com.feelshorts.video.VideoRepository;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

/** 검수 API: 탭 목록, 승인·거절, 태그 수정과 검증. 비밀번호는 실행마다 새로 만든 테스트 전용 값이다. */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
class ReviewApiIT {

    static final String PASSWORD = UUID.randomUUID().toString();

    @DynamicPropertySource
    static void admin(DynamicPropertyRegistry registry) {
        registry.add("feelshorts.admin.enabled", () -> "true");
        registry.add("feelshorts.admin.password", () -> PASSWORD);
    }

    @Autowired MockMvc mvc;
    @Autowired VideoRepository videos;

    RequestPostProcessor admin() {
        return httpBasic("admin", PASSWORD);
    }

    @BeforeEach
    @AfterEach
    void clean() {
        videos.deleteAll();
    }

    private Video tagged(String youtubeId) {
        Video v = new Video(youtubeId, "제목 " + youtubeId);
        v.setRole("위로");
        v.setSecondaryRole("힐링");
        v.setFormat("드라마");
        v.setTopics(List.of("관계", "가족"));
        v.setTopicConfidences(Map.of("관계", 0.8, "가족", 0.7));
        v.setKeywords(List.of("엄마"));
        v.setConfidence(new BigDecimal("0.70"));
        v.setRoleConfidence(new BigDecimal("0.80"));
        v.setTaggedAt(Instant.now());
        return videos.saveAndFlush(v);
    }

    private ResultActions review(long id, String body) throws Exception {
        return mvc.perform(post("/admin/api/videos/" + id + "/review")
                .with(admin()).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private static String edits(String role, String secondary, String topics, String format, String keywords, String stage) {
        return """
                {"status":"approved","edits":{"role":%s,"secondaryRole":%s,"topics":%s,"format":%s,"keywords":%s,"flowStage":%s}}
                """.formatted(role, secondary, topics, format, keywords, stage);
    }

    @Test
    void listsTabsWithCountsAndPaging() throws Exception {
        tagged("list0000001");
        tagged("list0000002");
        videos.save(new Video("untagged0001", "태깅 전"));

        mvc.perform(get("/admin/api/queue/counts").with(admin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.pending").value(2))
                .andExpect(jsonPath("$.approved").value(0));
        mvc.perform(get("/admin/api/videos?tab=pending&size=1").with(admin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(2))
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].role").value("위로"));
        mvc.perform(get("/admin/api/videos?tab=nope").with(admin())).andExpect(status().isBadRequest());
    }

    @Test
    void approvesAndRejectsAndCanFlipBack() throws Exception {
        Video v = tagged("flip0000001");

        review(v.getId(), "{\"status\":\"approved\"}")
                .andExpect(status().isOk()).andExpect(jsonPath("$.reviewStatus").value("approved"));
        review(v.getId(), "{\"status\":\"rejected\"}")
                .andExpect(status().isOk()).andExpect(jsonPath("$.reviewStatus").value("rejected"));

        assertThat(videos.findById(v.getId()).orElseThrow().getReviewStatus()).isEqualTo("rejected");
        assertThat(videos.countByReviewTab("rejected")).isEqualTo(1);
    }

    @Test
    void editKeepsTheOriginalAiVerdictOnlyOnce() throws Exception {
        Video v = tagged("edit0000001");

        review(v.getId(), edits("\"눈물\"", "null", "[\"관계\"]", "\"기타\"", "[\"엄마\",\"이별\"]", "null"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("눈물"))
                .andExpect(jsonPath("$.edited").value(true));
        review(v.getId(), edits("\"웃음\"", "null", "[\"관계\"]", "\"기타\"", "[\"엄마\"]", "null"))
                .andExpect(status().isOk());

        Video saved = videos.findById(v.getId()).orElseThrow();
        assertThat(saved.getRole()).isEqualTo("웃음");
        assertThat(saved.getSecondaryRole()).isNull();
        assertThat(saved.getTopicConfidences()).containsOnlyKeys("관계");
        assertThat(saved.getTagOriginal()).containsEntry("role", "위로").containsEntry("secondaryRole", "힐링");
        assertThat(saved.getTagOriginal().get("topics")).isEqualTo(List.of("관계", "가족"));
    }

    @Test
    void unchangedEditsDoNotCreateAnOriginalSnapshot() throws Exception {
        Video v = tagged("same0000001");

        review(v.getId(), edits("\"위로\"", "\"힐링\"", "[\"관계\",\"가족\"]", "\"드라마\"", "[\"엄마\"]", "null"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.edited").value(false));
    }

    @Test
    void rejectsValuesOutsideTheVocabulary() throws Exception {
        Video v = tagged("bad00000001");

        review(v.getId(), edits("\"슬픔\"", "null", "[]", "\"기타\"", "[]", "null"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.message").isNotEmpty());
        review(v.getId(), edits("\"위로\"", "null", "[]", "\"영화\"", "[]", "null")).andExpect(status().isBadRequest());
        review(v.getId(), edits("\"위로\"", "null", "[\"공부\",\"관계\",\"가족\",\"번아웃\"]", "\"기타\"", "[]", "null"))
                .andExpect(status().isBadRequest());
        review(v.getId(), edits("\"위로\"", "null", "[]", "\"기타\"", "[\"a\",\"b\",\"c\",\"d\"]", "null"))
                .andExpect(status().isBadRequest());
        review(v.getId(), edits("\"위로\"", "\"위로\"", "[]", "\"기타\"", "[]", "null")).andExpect(status().isBadRequest());
        review(v.getId(), edits("\"위로\"", "null", "[]", "\"기타\"", "[]", "\"끝\"")).andExpect(status().isBadRequest());
        review(v.getId(), "{\"status\":\"maybe\"}").andExpect(status().isBadRequest());

        assertThat(videos.findById(v.getId()).orElseThrow().getRole()).as("검증 실패는 아무것도 바꾸지 않는다").isEqualTo("위로");
    }

    @Test
    void approvingAVideoWithoutRoleIsRejectedButRejectingIsFine() throws Exception {
        Video v = tagged("norole00001");
        v.setRole(null);
        v.setSecondaryRole(null);
        v.setExcluded(true);
        videos.saveAndFlush(v);

        review(v.getId(), "{\"status\":\"approved\"}").andExpect(status().isBadRequest());
        review(v.getId(), "{\"status\":\"rejected\"}").andExpect(status().isOk());
    }

    @Test
    void studyRoleNeedsStudyTopicAndFocusStage() throws Exception {
        Video v = tagged("study000001");

        review(v.getId(), edits("\"학습\"", "null", "[\"관계\"]", "\"강연·토크\"", "[]", "\"집중\""))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.message").isNotEmpty());
        review(v.getId(), edits("\"학습\"", "null", "[\"공부\"]", "\"강연·토크\"", "[]", "\"시작\""))
                .andExpect(status().isBadRequest());
        review(v.getId(), edits("\"학습\"", "null", "[\"공부\"]", "\"강연·토크\"", "[]", "\"집중\""))
                .andExpect(status().isOk()).andExpect(jsonPath("$.role").value("학습"));
    }

    @Test
    void nullTopicEntryIsABadRequestNotAServerError() throws Exception {
        Video v = tagged("nulltopic001");

        review(v.getId(), edits("\"위로\"", "null", "[null]", "\"기타\"", "[]", "null"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void untaggedVideoCannotBeReviewed() throws Exception {
        Video v = videos.saveAndFlush(new Video("untagged0002", "태깅 전"));

        review(v.getId(), "{\"status\":\"rejected\"}").andExpect(status().isBadRequest());
        assertThat(videos.findById(v.getId()).orElseThrow().getTagOriginal()).isNull();
    }

    @Test
    void unknownVideoIsNotFound() throws Exception {
        review(999_999L, "{\"status\":\"approved\"}").andExpect(status().isNotFound());
    }

    @Test
    void reviewWithoutCredentialsOrCsrfIsRefused() throws Exception {
        Video v = tagged("auth0000001");
        String url = "/admin/api/videos/" + v.getId() + "/review";

        mvc.perform(post(url).with(csrf()).contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"approved\"}"))
                .andExpect(status().isUnauthorized());
        mvc.perform(post(url).with(admin()).contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"approved\"}"))
                .andExpect(status().isForbidden());
        assertThat(videos.findById(v.getId()).orElseThrow().getReviewStatus()).isEqualTo("pending");
    }

    @Test
    void csrfEndpointHandsOutAToken() throws Exception {
        // 쿠키 저장과 헤더 비교까지의 실제 흐름은 MockMvc 로는 쿠키가 보이지 않아, 앱을 띄워 curl 로 확인한다.
        mvc.perform(get("/admin/api/csrf").with(admin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.token").isNotEmpty());
    }
}
