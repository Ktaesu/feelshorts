package com.feelshorts.collect;

import java.time.Duration;
import java.util.List;

/** 테스트용 설정. 기본값은 운영 기본값과 같고 필요한 것만 바꾼다. */
final class TestProps {

    private TestProps() {
    }

    static CollectProperties with(List<String> queries, int maxSearchCalls, int budget, int maxPerChannel) {
        return new CollectProperties(
                false, false, "0 0 4 * * *", "Asia/Seoul", "test-key-not-real", "http://localhost:0", "KR", "ko",
                queries, List.of(), maxSearchCalls, 5, 30, 3,
                new CollectProperties.Quota(10_000, budget, 100, 1),
                new CollectProperties.Retry(List.of(Duration.ofSeconds(5), Duration.ofSeconds(15)),
                        Duration.ofSeconds(2), Duration.ofSeconds(5)),
                new CollectProperties.Filter(8, 180, 60, 50_000, 0.01, 50, maxPerChannel, 1.0));
    }

    /** 로컬 가짜 서버용: 재시도 대기 2번(총 3회 시도), 예산 8,000. */
    static CollectProperties forServer(String baseUrl, String apiKey) {
        return forServer(baseUrl, apiKey, Duration.ofSeconds(5));
    }

    static CollectProperties forServer(String baseUrl, String apiKey, Duration readTimeout) {
        return new CollectProperties(
                false, false, "0 0 4 * * *", "Asia/Seoul", apiKey, baseUrl, "KR", "ko",
                List.of(), List.of(), 20, 5, 30, 3,
                new CollectProperties.Quota(10_000, 8000, 100, 1),
                new CollectProperties.Retry(List.of(Duration.ofSeconds(5), Duration.ofSeconds(15)),
                        Duration.ofSeconds(2), readTimeout),
                new CollectProperties.Filter(8, 180, 60, 50_000, 0.01, 50, 2, 1.0));
    }

    static CollectProperties defaults() {
        return with(List.of(), 20, 8000, 2);
    }
}
