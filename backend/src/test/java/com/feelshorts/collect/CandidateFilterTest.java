package com.feelshorts.collect;

import static org.assertj.core.api.Assertions.assertThat;

import com.feelshorts.collect.CandidateFilter.Reject;
import org.junit.jupiter.api.Test;

class CandidateFilterTest {

    private final CandidateFilter filter = new CandidateFilter(TestProps.defaults());

    private YouTubeVideo.Builder ok() {
        return YouTubeVideo.builder("vid00000001").title("감동적인 이야기");
    }

    private void assertRejected(YouTubeVideo v, Reject reason) {
        CandidateFilter.Decision d = filter.evaluate(v);
        assertThat(d.accepted()).isFalse();
        assertThat(d.reject()).isEqualTo(reason);
    }

    @Test
    void goodVideoIsAccepted() {
        CandidateFilter.Decision d = filter.evaluate(ok().build());
        assertThat(d.accepted()).isTrue();
        assertThat(d.needsHumanCheck()).isFalse();
    }

    @Test
    void landscapeVideoIsRejected_portraitSquareAndUnknownPass() {
        assertRejected(ok().embedSize(720, 405).build(), Reject.NOT_VERTICAL); // 16:9, 30초라도 가로
        assertThat(filter.evaluate(ok().embedSize(405, 720).build()).accepted()).isTrue();
        assertThat(filter.evaluate(ok().embedSize(720, 720).build()).accepted()).isTrue();
        assertThat(filter.evaluate(ok().build()).accepted()).isTrue(); // 크기를 모르면 통과
        assertThat(filter.evaluate(ok().embedSize(720, null).build()).accepted()).isTrue();
    }

    @Test
    void notEmbeddableIsRejected_andUnknownEmbeddableToo() {
        assertRejected(ok().embeddable(false).build(), Reject.NOT_EMBEDDABLE);
        assertRejected(ok().embeddable(null).build(), Reject.NOT_EMBEDDABLE);
    }

    @Test
    void madeForKidsIsRejected_andUnknownToo() {
        assertRejected(ok().madeForKids(true).build(), Reject.MADE_FOR_KIDS);
        assertRejected(ok().madeForKids(null).build(), Reject.MADE_FOR_KIDS);
    }

    @Test
    void durationBoundaries() {
        assertThat(filter.evaluate(ok().durationSeconds(60).build()).accepted()).isTrue();
        assertThat(filter.evaluate(ok().durationSeconds(60).build()).needsHumanCheck()).isFalse();
        // 61~180초: 통과하되 사람이 길이(가로 영상 여부)를 확인한다
        CandidateFilter.Decision long61 = filter.evaluate(ok().durationSeconds(61).build());
        assertThat(long61.accepted()).isTrue();
        assertThat(long61.needsHumanCheck()).isTrue();
        assertThat(filter.evaluate(ok().durationSeconds(180).build()).accepted()).isTrue();
        assertRejected(ok().durationSeconds(181).build(), Reject.TOO_LONG);
        assertRejected(ok().durationSeconds(7).build(), Reject.TOO_SHORT);
        assertThat(filter.evaluate(ok().durationSeconds(8).build()).accepted()).isTrue();
        assertRejected(ok().durationSeconds(null).build(), Reject.DURATION_UNKNOWN);
    }

    @Test
    void languageUsesAudioLanguageFirst() {
        assertThat(filter.evaluate(ok().defaultAudioLanguage("ko-KR").build()).accepted()).isTrue();
        assertRejected(ok().defaultAudioLanguage("en").build(), Reject.NOT_KOREAN);
        assertRejected(ok().defaultAudioLanguage("ja").title("한국어 제목이어도").build(), Reject.NOT_KOREAN);
        // 오디오 언어가 없으면 기본 언어
        assertRejected(ok().defaultAudioLanguage(null).defaultLanguage("en").build(), Reject.NOT_KOREAN);
        assertThat(filter.evaluate(ok().defaultAudioLanguage(null).defaultLanguage("ko").build()).accepted()).isTrue();
    }

    @Test
    void languageFallsBackToHangulWhenNoLanguageField() {
        YouTubeVideo.Builder noLang = ok().defaultAudioLanguage(null).defaultLanguage(null);
        assertThat(filter.evaluate(noLang.build()).accepted()).isTrue();
        assertRejected(noLang.title("Sad moments").channelTitle("Some Channel").build(), Reject.NOT_KOREAN);
        // 채널명이 한글이면 통과
        assertThat(filter.evaluate(noLang.title("Sad moments").channelTitle("감동채널").build()).accepted()).isTrue();
    }

    @Test
    void notPublicOrLiveOrBlockedIsRejected() {
        assertRejected(ok().privacyStatus("private").build(), Reject.NOT_PUBLIC);
        assertRejected(ok().uploadStatus("uploaded").build(), Reject.NOT_PUBLIC);
        assertRejected(ok().liveBroadcastContent("live").build(), Reject.NOT_PUBLIC);
        assertRejected(ok().blockedInRegion(true).build(), Reject.REGION_BLOCKED);
    }

    @Test
    void qualityThresholds() {
        assertRejected(ok().viewCount(49_999L).likeCount(5_000L).build(), Reject.LOW_VIEWS);
        assertRejected(ok().viewCount(null).build(), Reject.LOW_VIEWS);
        // 좋아요율 1.0% 미만 (AI 양산 영상은 0.1% 안팎)
        assertRejected(ok().viewCount(100_000L).likeCount(999L).build(), Reject.LOW_LIKE_RATIO);
        assertThat(filter.evaluate(ok().viewCount(100_000L).likeCount(1_000L).build()).accepted()).isTrue();
        assertRejected(ok().likeCount(null).build(), Reject.LOW_LIKE_RATIO); // 좋아요 숨김
        assertRejected(ok().commentCount(49L).build(), Reject.LOW_COMMENTS);
        assertRejected(ok().commentCount(null).build(), Reject.LOW_COMMENTS); // 댓글 꺼짐
        assertThat(filter.evaluate(ok().commentCount(50L).build()).accepted()).isTrue();
    }

    @Test
    void firstMatchingReasonWins() {
        // 임베드 불가 + 너무 김: 앞 순서(임베드)가 이유로 남는다
        assertRejected(ok().embeddable(false).durationSeconds(500).build(), Reject.NOT_EMBEDDABLE);
    }
}
