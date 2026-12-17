package com.feelshorts.feed;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.feelshorts.feed.FeedDtos.FeedItem;
import com.feelshorts.feed.FeedDtos.FeedPage;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.server.ResponseStatusException;

/** 피드 API 계약 (요청 파라미터, 응답 JSON 형태, 오류 응답). 프론트엔드가 이 테스트를 계약으로 본다. */
class FeedControllerTest {

    FeedService service = mock(FeedService.class);
    MockMvc mvc = MockMvcBuilders.standaloneSetup(new FeedController(service)).build();

    @Test
    void 응답은_items_와_nextCursor_뿐이고_영상은_화면용_필드만_가진다() throws Exception {
        when(service.page("위로", 2, null)).thenReturn(new FeedPage(
                List.of(new FeedItem("abc123", "제목", "채널", 45, "위로", "드라마"),
                        new FeedItem("def456", "제목2", null, null, "위로", "기타")),
                "Y3Vyc29y"));

        mvc.perform(get("/api/feed").param("role", "위로").param("size", "2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$.nextCursor").value("Y3Vyc29y"))
                .andExpect(jsonPath("$.items[0].youtubeId").value("abc123"))
                .andExpect(jsonPath("$.items[0].title").value("제목"))
                .andExpect(jsonPath("$.items[0].channel").value("채널"))
                .andExpect(jsonPath("$.items[0].duration").value(45))
                .andExpect(jsonPath("$.items[0].role").value("위로"))
                .andExpect(jsonPath("$.items[0].format").value("드라마"))
                .andExpect(jsonPath("$.items[0].length()").value(6))
                .andExpect(jsonPath("$.items[1].channel").value((Object) null))
                .andExpect(jsonPath("$.items[1].duration").value((Object) null));
    }

    @Test
    void size_기본값은_10이고_cursor_는_그대로_넘어간다() throws Exception {
        when(service.page(any(), any(Integer.class), any())).thenReturn(new FeedPage(List.of(), null));

        mvc.perform(get("/api/feed").param("role", "힐링").param("cursor", "abc"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items").isEmpty())
                .andExpect(jsonPath("$.nextCursor").value((Object) null));
        verify(service).page(eq("힐링"), eq(10), eq("abc"));
    }

    @Test
    void 잘못된_입력은_400_과_message_를_돌려준다() throws Exception {
        when(service.page(eq("없는역할"), any(Integer.class), any()))
                .thenThrow(new ResponseStatusException(HttpStatus.BAD_REQUEST, "role 이 올바르지 않다"));

        mvc.perform(get("/api/feed").param("role", "없는역할"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("role 이 올바르지 않다"));
        mvc.perform(get("/api/feed"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").exists());
        mvc.perform(get("/api/feed").param("role", "위로").param("size", "abc"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").exists());
    }
}
