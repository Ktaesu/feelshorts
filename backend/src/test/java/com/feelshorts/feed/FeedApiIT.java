package com.feelshorts.feed;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.feelshorts.TestcontainersConfiguration;
import com.feelshorts.video.Video;
import com.feelshorts.video.VideoRepository;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** 공개 피드: 노출 조건, 인증 없이 호출, 커서 페이지네이션, 입력 검증 (실제 PostgreSQL). */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
class FeedApiIT {

    @Autowired MockMvc mvc;
    @Autowired VideoRepository videos;
    final JsonMapper json = new JsonMapper();

    @BeforeEach
    @AfterEach
    void clean() {
        videos.deleteAll();
    }

    private void save(String id, String role, String status, Consumer<Video> tweak) {
        Video v = new Video(id, "제목 " + id);
        v.setChannel("채널");
        v.setDuration(30);
        v.setRole(role);
        v.setFormat("기타");
        v.setReviewStatus(status);
        tweak.accept(v);
        videos.saveAndFlush(v);
    }

    private JsonNode call(String query, int expectedStatus) throws Exception {
        String body = mvc.perform(get("/api/feed?" + query)).andExpect(status().is(expectedStatus))
                .andReturn().getResponse().getContentAsString();
        return json.readTree(body);
    }

    @Test
    void 승인된_안전한_영상만_나오고_로그인_없이_호출된다() throws Exception {
        save("ok1", "위로", "approved", v -> { });
        save("pending", "위로", "pending", v -> { });
        save("auto", "위로", "auto", v -> { });
        save("rejected", "위로", "rejected", v -> { });
        save("excluded", "위로", "approved", v -> v.setExcluded(true));
        save("unsafe", "위로", "approved", v -> v.setUnsafe(true));
        save("gone", "위로", "approved", v -> v.setAvailable(false));
        save("other", "웃음", "approved", v -> { });
        // 검수 필요 표시가 남아 있어도 사람이 승인했으면 나간다 (5-2)
        save("reviewed", "위로", "approved", v -> v.setNeedsReview(true));

        JsonNode res = call("role=위로&size=30", 200);

        Set<String> ids = new HashSet<>();
        res.get("items").forEach(n -> ids.add(n.get("youtubeId").asString()));
        assertThat(ids).containsExactlyInAnyOrder("ok1", "reviewed");
        assertThat(res.get("nextCursor").isNull()).isTrue();
        // 내부 필드는 응답에 없다
        JsonNode item = res.get("items").get(0);
        List<String> fields = new ArrayList<>();
        item.propertyNames().forEach(fields::add);
        assertThat(fields).containsExactlyInAnyOrder("youtubeId", "title", "channel", "duration", "role", "format");
    }

    @Test
    void 커서로_끝까지_넘기면_중복도_누락도_없고_새_요청은_순서가_달라진다() throws Exception {
        for (int i = 0; i < 25; i++) {
            save("v" + i, "눈물", "approved", v -> { });
        }
        List<String> seen = new ArrayList<>();
        String cursor = null;
        int pages = 0;
        do {
            JsonNode res = call("role=눈물&size=10" + (cursor == null ? "" : "&cursor=" + cursor), 200);
            res.get("items").forEach(n -> seen.add(n.get("youtubeId").asString()));
            cursor = res.get("nextCursor").isNull() ? null : res.get("nextCursor").asString();
            pages++;
        } while (cursor != null);

        assertThat(pages).isEqualTo(3);
        assertThat(seen).hasSize(25).doesNotHaveDuplicates();

        List<String> second = new ArrayList<>();
        call("role=눈물&size=30", 200).get("items").forEach(n -> second.add(n.get("youtubeId").asString()));
        List<String> third = new ArrayList<>();
        call("role=눈물&size=30", 200).get("items").forEach(n -> third.add(n.get("youtubeId").asString()));
        assertThat(second).hasSize(25);
        assertThat(second).isNotEqualTo(third); // 시드가 달라 25! 중 같은 순서일 확률은 사실상 0
    }

    @Test
    void 영상이_없으면_빈_목록이다() throws Exception {
        JsonNode res = call("role=학습", 200);
        assertThat(res.get("items")).isEmpty();
        assertThat(res.get("nextCursor").isNull()).isTrue();
    }

    @Test
    void 잘못된_입력은_400이다() throws Exception {
        call("role=없는역할", 400);
        call("role=위로&size=0", 400);
        call("role=위로&size=31", 400);
        call("role=위로&cursor=%EC%93%B0%EB%A0%88%EA%B8%B0", 400);
        call("role=위로&cursor=!!!", 400);
        call("size=5", 400);
    }
}
