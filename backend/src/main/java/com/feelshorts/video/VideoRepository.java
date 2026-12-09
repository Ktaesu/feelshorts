package com.feelshorts.video;

import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface VideoRepository extends JpaRepository<Video, Long> {

    Optional<Video> findByYoutubeId(String youtubeId);

    boolean existsByYoutubeId(String youtubeId);

    /** 행을 잠그고 읽는다 (SELECT ... FOR UPDATE). 같은 영상의 검수 요청을 줄 세워, 서로의 태그 조합 검증을 깨뜨리지 않게 한다. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select v from Video v where v.id = :id")
    Optional<Video> findByIdForUpdate(@Param("id") Long id);

    List<Video> findByReviewStatusOrderByCreatedAtDesc(String reviewStatus);

    /**
     * 태깅 대상 id: 아직 태깅 안 됐고(tagged_at IS NULL) 볼 수 있는(is_available) 영상.
     * 실패한 적 없는 영상이 먼저, 그다음 오래전에 실패한 순이다 (V2 의 idx_videos_tag_queue). 영구 실패가 상한에 닿은 영상은 뺀다.
     */
    @Query(value = """
            SELECT id FROM videos
            WHERE tagged_at IS NULL AND is_available AND tag_attempts < :maxFailedAttempts
            ORDER BY tag_failed_at NULLS FIRST, created_at, id
            LIMIT :limit
            """, nativeQuery = true)
    List<Long> findTaggingTargetIds(@Param("limit") int limit, @Param("maxFailedAttempts") int maxFailedAttempts);

    /** since 이후에 태깅됐거나 태깅에 실패한 영상 수 (하루 처리량 상한 계산용). 영상 단위로 센다. */
    @Query(value = """
            SELECT count(*) FROM videos
            WHERE tagged_at >= CAST(:since AS timestamptz) OR tag_failed_at >= CAST(:since AS timestamptz)
            """, nativeQuery = true)
    long countTaggingActivitySince(@Param("since") java.time.Instant since);

    /**
     * 검수 화면 탭의 영상 (tab 은 {@link ReviewTab#key()}). 태깅된 영상만 나온다.
     * pending 상태는 제외 후보 > 위험·검수필요 > 일반 순으로 한 탭에만 들어가고, 일반 대기는 확신도 높은 순이다.
     */
    @Query(value = """
            SELECT * FROM videos
            WHERE tagged_at IS NOT NULL AND (
                  (:tab = 'pending'  AND review_status = 'pending'
                        AND NOT excluded AND NOT exclude_candidate AND NOT unsafe AND NOT needs_review)
               OR (:tab = 'exclude'  AND review_status = 'pending' AND (excluded OR exclude_candidate))
               OR (:tab = 'risk'     AND review_status = 'pending'
                        AND NOT excluded AND NOT exclude_candidate AND (unsafe OR needs_review))
               OR (:tab = 'approved' AND review_status = 'approved')
               OR (:tab = 'rejected' AND review_status = 'rejected'))
            ORDER BY CASE WHEN :tab = 'pending' THEN confidence END DESC NULLS LAST, updated_at DESC, id DESC
            LIMIT :limit OFFSET :offset
            """, nativeQuery = true)
    List<Video> findByReviewTab(@Param("tab") String tab, @Param("limit") int limit, @Param("offset") long offset);

    /** {@link #findByReviewTab} 와 같은 조건의 개수. */
    @Query(value = """
            SELECT count(*) FROM videos
            WHERE tagged_at IS NOT NULL AND (
                  (:tab = 'pending'  AND review_status = 'pending'
                        AND NOT excluded AND NOT exclude_candidate AND NOT unsafe AND NOT needs_review)
               OR (:tab = 'exclude'  AND review_status = 'pending' AND (excluded OR exclude_candidate))
               OR (:tab = 'risk'     AND review_status = 'pending'
                        AND NOT excluded AND NOT exclude_candidate AND (unsafe OR needs_review))
               OR (:tab = 'approved' AND review_status = 'approved')
               OR (:tab = 'rejected' AND review_status = 'rejected'))
            """, nativeQuery = true)
    long countByReviewTab(@Param("tab") String tab);

    /** topics 배열에 주제가 들어 있는 영상 (GIN 인덱스를 탈 수 있는 topics @> ARRAY[...] 형태). */
    @Query(value = "SELECT * FROM videos WHERE topics @> ARRAY[CAST(:topic AS text)]", nativeQuery = true)
    List<Video> findByTopic(@Param("topic") String topic);
}
