package com.feelshorts.video;

import static org.assertj.core.api.Assertions.assertThat;

import com.feelshorts.TestcontainersConfiguration;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

/** 검수 탭 분류: 한 영상은 한 탭에만 나오고, 태깅 전 영상은 어디에도 나오지 않는다. */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
class ReviewTabQueryTest {

    @Autowired VideoRepository videos;

    @BeforeEach
    @AfterEach
    void clean() {
        videos.deleteAll();
    }

    private Video tagged(String youtubeId, String confidence) {
        Video v = new Video(youtubeId, "제목 " + youtubeId);
        v.setRole("위로");
        v.setFormat("기타");
        v.setConfidence(new BigDecimal(confidence));
        v.setTaggedAt(Instant.now());
        return v;
    }

    private List<String> ids(String tab) {
        return videos.findByReviewTab(tab, 50, 0).stream().map(Video::getYoutubeId).toList();
    }

    @Test
    void pendingTabIsOrderedByConfidenceDescending() {
        videos.save(tagged("low00000001", "0.60"));
        videos.save(tagged("high0000001", "0.95"));
        videos.save(tagged("mid00000001", "0.80"));

        assertThat(ids("pending")).containsExactly("high0000001", "mid00000001", "low00000001");
        assertThat(videos.countByReviewTab("pending")).isEqualTo(3);
    }

    @Test
    void eachPendingVideoLandsInExactlyOneTabByPriority() {
        Video plain = tagged("plain000001", "0.90");
        Video risk = tagged("risk0000001", "0.90");
        risk.setNeedsReview(true);
        Video excluded = tagged("excl0000001", "0.90");
        excluded.setExcluded(true);
        Video candidateAndRisk = tagged("both0000001", "0.90");
        candidateAndRisk.setExcludeCandidate(true);
        candidateAndRisk.setUnsafe(true);
        videos.saveAll(List.of(plain, risk, excluded, candidateAndRisk));

        assertThat(ids("pending")).containsExactly("plain000001");
        assertThat(ids("risk")).containsExactly("risk0000001");
        assertThat(ids("exclude")).containsExactlyInAnyOrder("excl0000001", "both0000001");
    }

    @Test
    void approvedAndRejectedFollowReviewStatusRegardlessOfFlags() {
        Video approved = tagged("appr0000001", "0.90");
        approved.setReviewStatus("approved");
        approved.setNeedsReview(true);
        Video rejected = tagged("rej00000001", "0.40");
        rejected.setReviewStatus("rejected");
        rejected.setExcluded(true);
        videos.saveAll(List.of(approved, rejected));

        assertThat(ids("approved")).containsExactly("appr0000001");
        assertThat(ids("rejected")).containsExactly("rej00000001");
        assertThat(ids("pending")).isEmpty();
        assertThat(ids("risk")).isEmpty();
        assertThat(ids("exclude")).isEmpty();
    }

    @Test
    void untaggedVideosAppearInNoTab() {
        videos.save(new Video("untagged0001", "아직 태깅 전"));

        for (ReviewTab tab : ReviewTab.values()) {
            assertThat(ids(tab.key())).as(tab.key()).isEmpty();
            assertThat(videos.countByReviewTab(tab.key())).as(tab.key()).isZero();
        }
    }

    @Test
    void pagingUsesLimitAndOffset() {
        for (int i = 1; i <= 5; i++) {
            videos.save(tagged("page000000" + i, "0.9" + i));
        }

        assertThat(videos.findByReviewTab("pending", 2, 0)).hasSize(2);
        assertThat(videos.findByReviewTab("pending", 2, 4)).hasSize(1);
    }
}
