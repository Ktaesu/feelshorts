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

    /** topics 배열에 주제가 들어 있는 영상 (GIN 인덱스를 탈 수 있는 topics @> ARRAY[...] 형태). */
    @Query(value = "SELECT * FROM videos WHERE topics @> ARRAY[CAST(:topic AS text)]", nativeQuery = true)
    List<Video> findByTopic(@Param("topic") String topic);
}
