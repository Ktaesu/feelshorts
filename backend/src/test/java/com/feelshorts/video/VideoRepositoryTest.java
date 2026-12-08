package com.feelshorts.video;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.feelshorts.TestcontainersConfiguration;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

@Import(TestcontainersConfiguration.class)
@SpringBootTest
class VideoRepositoryTest {

    @Autowired VideoRepository videos;
    @Autowired JdbcTemplate jdbc;

    @AfterEach
    void clean() {
        videos.deleteAll();
    }

    @Test
    void flywayAppliedV1() {
        Boolean ok = jdbc.queryForObject(
                "SELECT success FROM flyway_schema_history WHERE version = '1'", Boolean.class);
        assertThat(ok).isTrue();
    }

    @Test
    void arrayColumnsHaveGinIndexes() {
        List<String> defs = jdbc.queryForList(
                "SELECT indexdef FROM pg_indexes WHERE tablename = 'videos' AND indexdef LIKE '%USING gin%'",
                String.class);
        assertThat(defs).hasSize(2);
    }

    @Test
    void saveAndReadBackTaggedVideo() {
        Video v = new Video("abc123XYZ_0", "번아웃은 게으름이 아니에요");
        v.setChannel("테스트 채널");
        v.setDuration(42);
        v.setRole("위로");
        v.setTopics(List.of("번아웃", "공부"));
        v.setTopicConfidences(Map.of("번아웃", 0.85, "공부", 0.6));
        v.setKeywords(List.of("정처기"));
        v.setFormat("기타");
        v.setRoleConfidence(new BigDecimal("0.82"));
        v.setConfidence(new BigDecimal("0.60"));
        v.setUnsafeReasons(List.of((short) 4));
        v.setEvidence(List.of("제목: \"번아웃은 게으름이 아니에요\""));
        videos.saveAndFlush(v);

        Video found = videos.findByYoutubeId("abc123XYZ_0").orElseThrow();
        assertThat(found.getTopics()).containsExactly("번아웃", "공부");
        assertThat(found.getTopicConfidences()).containsEntry("번아웃", 0.85);
        assertThat(found.getKeywords()).containsExactly("정처기");
        assertThat(found.getUnsafeReasons()).containsExactly((short) 4);
        assertThat(found.getReviewStatus()).isEqualTo("pending");
        assertThat(found.isAvailable()).isTrue();
        assertThat(found.getCreatedAt()).isNotNull();
        assertThat(videos.findByTopic("공부")).hasSize(1);
        assertThat(videos.findByTopic("가족")).isEmpty();
    }

    @Test
    void youtubeIdMustBeUnique() {
        videos.saveAndFlush(new Video("dup00000001", "첫 번째"));
        assertThatThrownBy(() -> videos.saveAndFlush(new Video("dup00000001", "두 번째")))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void dbRejectsValuesOutsideTagGuide() {
        Video badRole = new Video("bad00000001", "x");
        badRole.setRole("슬픔");
        assertThatThrownBy(() -> videos.saveAndFlush(badRole))
                .isInstanceOf(DataIntegrityViolationException.class);

        Video badTopic = new Video("bad00000002", "x");
        badTopic.setTopics(List.of("연애"));
        assertThatThrownBy(() -> videos.saveAndFlush(badTopic))
                .isInstanceOf(DataIntegrityViolationException.class);

        Video badStatus = new Video("bad00000003", "x");
        badStatus.setReviewStatus("maybe");
        assertThatThrownBy(() -> videos.saveAndFlush(badStatus))
                .isInstanceOf(DataIntegrityViolationException.class);
    }
}
