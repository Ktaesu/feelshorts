package com.feelshorts.video;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface VideoRepository extends JpaRepository<Video, Long> {

    Optional<Video> findByYoutubeId(String youtubeId);

    boolean existsByYoutubeId(String youtubeId);

    List<Video> findByReviewStatusOrderByCreatedAtDesc(String reviewStatus);

    /**
     * 태깅 대상 id: 아직 태깅 안 됐고(tagged_at IS NULL) 볼 수 있는(is_available) 영상.
     * 실패한 적 없는 영상이 먼저, 그다음 오래전에 실패한 순이다 (V2 의 idx_videos_tag_queue).
     */
    @Query(value = """
            SELECT id FROM videos
            WHERE tagged_at IS NULL AND is_available
            ORDER BY tag_failed_at NULLS FIRST, created_at, id
            LIMIT :limit
            """, nativeQuery = true)
    List<Long> findTaggingTargetIds(@Param("limit") int limit);

    /** topics 배열에 주제가 들어 있는 영상 (GIN 인덱스를 탈 수 있는 topics @> ARRAY[...] 형태). */
    @Query(value = "SELECT * FROM videos WHERE topics @> ARRAY[CAST(:topic AS text)]", nativeQuery = true)
    List<Video> findByTopic(@Param("topic") String topic);
}
