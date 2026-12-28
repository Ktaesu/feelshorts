package com.feelshorts.feed;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.feelshorts.TestcontainersConfiguration;
import com.feelshorts.collect.CommentsDisabledException;
import com.feelshorts.collect.QuotaExhaustedException;
import com.feelshorts.collect.YouTubeApi;
import com.feelshorts.collect.YouTubeApiException;
import com.feelshorts.collect.YouTubeComment;
import com.feelshorts.video.Video;
import com.feelshorts.video.VideoRepository;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** 공개 댓글 API: 피드에 나가는 영상만, 캐시, 댓글 꺼짐·쿼터·API 오류, 입력 검증 (실제 PostgreSQL, YouTube 는 가짜). */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
class CommentApiIT {

    @Autowired MockMvc mvc;
    @Autowired VideoRepository videos;
    @MockitoBean YouTubeApi youtube;
    final JsonMapper json = new JsonMapper();

    @BeforeEach
    @AfterEach
    void clean() {
        videos.deleteAll();
        Mockito.reset(youtube);
    }

    private void save(String id, String status, Consumer<Video> tweak) {
        Video v = new Video(id, "제목 " + id);
        v.setChannel("채널");
        v.setDuration(30);
        v.setRole("눈물");
        v.setFormat("기타");
        v.setReviewStatus(status);
        tweak.accept(v);
        videos.saveAndFlush(v);
    }

    private JsonNode call(String id, int expectedStatus) throws Exception {
        String body = mvc.perform(get("/api/comments?youtubeId=" + id)).andExpect(status().is(expectedStatus))
                .andReturn().getResponse().getContentAsString();
        return json.readTree(body);
    }

    @Test
    void 피드에_나가는_영상의_댓글을_로그인_없이_준다() throws Exception {
        save("cmtOk0001", "approved", v -> { });
        when(youtube.fetchComments(eq("cmtOk0001"), anyInt()))
                .thenReturn(List.of(new YouTubeComment("@하나", "눈물 났어요", 7, "2026-12-01T00:00:00Z")));

        JsonNode res = call("cmtOk0001", 200);

        assertThat(res.get("disabled").asBoolean()).isFalse();
        assertThat(res.get("items")).hasSize(1);
        JsonNode c = res.get("items").get(0);
        assertThat(c.get("author").asString()).isEqualTo("@하나");
        assertThat(c.get("text").asString()).isEqualTo("눈물 났어요");
        assertThat(c.get("likeCount").asLong()).isEqualTo(7);
        assertThat(c.get("publishedAt").asString()).isEqualTo("2026-12-01T00:00:00Z");
    }

    @Test
    void 피드에_안_나가는_영상이나_없는_영상은_YouTube_를_부르지_않고_404() throws Exception {
        save("pend00001", "pending", v -> { });
        save("rej000001", "rejected", v -> { });
        save("excl00001", "approved", v -> v.setExcluded(true));
        save("unsafe0001", "approved", v -> v.setUnsafe(true));
        save("gone00001", "approved", v -> v.setAvailable(false));

        for (String id : List.of("pend00001", "rej000001", "excl00001", "unsafe0001", "gone00001", "nothere001")) {
            assertThat(call(id, 404).get("message").asString()).isNotBlank();
        }
        verify(youtube, never()).fetchComments(Mockito.anyString(), anyInt());
    }

    @Test
    void 같은_영상은_캐시해서_YouTube_를_한_번만_부른다() throws Exception {
        save("cache0001", "approved", v -> { });
        when(youtube.fetchComments(eq("cache0001"), anyInt())).thenReturn(List.of(new YouTubeComment("a", "b", 1, null)));

        call("cache0001", 200);
        call("cache0001", 200);

        verify(youtube, times(1)).fetchComments(eq("cache0001"), anyInt());
    }

    @Test
    void 같은_영상의_동시_요청은_YouTube_호출을_나눠_쓴다() throws Exception {
        save("conc00001", "approved", v -> { });
        CountDownLatch entered = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        when(youtube.fetchComments(eq("conc00001"), anyInt())).thenAnswer(inv -> {
            entered.countDown();
            release.await(5, TimeUnit.SECONDS);
            return List.of(new YouTubeComment("a", "b", 1, null));
        });

        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Future<JsonNode> first = pool.submit(() -> call("conc00001", 200));
            assertThat(entered.await(5, TimeUnit.SECONDS)).isTrue();
            Future<JsonNode> second = pool.submit(() -> call("conc00001", 200));
            Thread.sleep(300); // 두 번째 요청이 진행 중인 첫 요청에 합류할 시간
            release.countDown();

            for (Future<JsonNode> f : List.of(first, second)) {
                JsonNode items = f.get(10, TimeUnit.SECONDS).get("items");
                assertThat(items).hasSize(1);
                assertThat(items.get(0).get("author").asString()).isEqualTo("a");
                assertThat(items.get(0).get("text").asString()).isEqualTo("b");
                assertThat(items.get(0).get("likeCount").asLong()).isEqualTo(1);
            }
        } finally {
            release.countDown();
            pool.shutdownNow();
        }
        verify(youtube, times(1)).fetchComments(eq("conc00001"), anyInt());
    }

    @Test
    void 댓글이_꺼진_영상은_빈_목록과_disabled_를_주고_이것도_캐시한다() throws Exception {
        save("off000001", "approved", v -> { });
        when(youtube.fetchComments(eq("off000001"), anyInt())).thenThrow(new CommentsDisabledException("꺼짐"));

        JsonNode res = call("off000001", 200);
        call("off000001", 200);

        assertThat(res.get("disabled").asBoolean()).isTrue();
        assertThat(res.get("items")).isEmpty();
        verify(youtube, times(1)).fetchComments(eq("off000001"), anyInt());
    }

    @Test
    void 쿼터가_없으면_503_그_밖의_API_오류는_502_이고_캐시하지_않는다() throws Exception {
        save("quota0001", "approved", v -> { });
        save("err000001", "approved", v -> { });
        when(youtube.fetchComments(eq("quota0001"), anyInt())).thenThrow(new QuotaExhaustedException("소진"));
        when(youtube.fetchComments(eq("err000001"), anyInt())).thenThrow(new YouTubeApiException("HTTP 500", 500));

        assertThat(call("quota0001", 503).get("message").asString()).isNotBlank();
        assertThat(call("err000001", 502).get("message").asString()).isNotBlank();
        // 실패는 캐시하지 않으므로 다시 부르면 YouTube 를 다시 호출한다
        when(youtube.fetchComments(eq("err000001"), anyInt())).thenReturn(List.of());
        call("err000001", 200);
        verify(youtube, times(2)).fetchComments(eq("err000001"), anyInt());
    }

    @Test
    void youtubeId_가_없거나_형식이_틀리면_400() throws Exception {
        assertThat(mvc.perform(get("/api/comments")).andExpect(status().isBadRequest()).andReturn().getResponse()
                .getContentAsString()).contains("message");
        call("a%20b", 400);
        call("abc", 400);
        verify(youtube, never()).fetchComments(Mockito.anyString(), anyInt());
    }
}
