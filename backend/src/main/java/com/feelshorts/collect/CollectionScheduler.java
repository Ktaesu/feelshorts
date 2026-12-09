package com.feelshorts.collect;

import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 정해진 시각에 수집을 돌린다. 기본은 꺼져 있다 (feelshorts.collect.enabled=true 로 켠다).
 * 켰는데 API 키가 없으면 첫 실행에서 조용히 실패하는 대신 기동 때 바로 실패한다.
 */
@Component
@ConditionalOnProperty(prefix = "feelshorts.collect", name = "enabled", havingValue = "true")
public class CollectionScheduler {

    private static final Logger log = LoggerFactory.getLogger(CollectionScheduler.class);

    private final CollectionService service;
    private final CollectProperties props;

    public CollectionScheduler(CollectionService service, CollectProperties props) {
        this.service = service;
        this.props = props;
    }

    @PostConstruct
    void requireApiKey() {
        if (props.apiKey() == null || props.apiKey().isBlank()) {
            throw new IllegalStateException("feelshorts.collect.enabled=true 인데 YOUTUBE_API_KEY 가 비어 있다");
        }
    }

    @Scheduled(cron = "${feelshorts.collect.cron:0 0 4 * * *}", zone = "${feelshorts.collect.zone:Asia/Seoul}")
    public void scheduledRun() {
        try {
            service.run();
        } catch (RuntimeException e) {
            // 예외가 스케줄러 밖으로 새도 다음 실행은 계속되지만, 원인을 로그에 남긴다 (키는 메시지에 없다)
            log.error("예약된 수집 실행이 실패했다", e);
        }
    }
}
