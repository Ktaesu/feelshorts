package com.feelshorts.tagging;

import java.util.concurrent.atomic.AtomicBoolean;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 태깅 배치 스케줄러. 기본은 꺼짐이고 feelshorts.tagging.enabled=true 일 때만 등록된다.
 * 켰는데 GEMINI_API_KEY 가 없으면 기동 때 실패한다 (조용히 아무것도 안 하는 것보다 낫다).
 */
@Component
@ConditionalOnProperty(prefix = "feelshorts.tagging", name = "enabled", havingValue = "true")
public class TaggingBatch {

    private static final Logger log = LoggerFactory.getLogger(TaggingBatch.class);

    private final TaggingService service;
    private final AtomicBoolean running = new AtomicBoolean(false);

    public TaggingBatch(TaggingService service, TaggingProperties props) {
        if (!props.gemini().hasApiKey()) {
            throw new IllegalStateException("feelshorts.tagging.enabled=true 인데 GEMINI_API_KEY 가 설정되지 않음");
        }
        this.service = service;
    }

    @Scheduled(
            fixedDelayString = "${feelshorts.tagging.schedule.fixed-delay:PT30M}",
            initialDelayString = "${feelshorts.tagging.schedule.initial-delay:PT1M}")
    public void run() {
        // 이전 실행이 아직 도는 중이면 겹쳐 돌리지 않는다 (같은 영상을 두 번 태깅하지 않게)
        if (!running.compareAndSet(false, true)) {
            log.warn("이전 태깅 배치가 아직 실행 중이라 건너뜀");
            return;
        }
        try {
            service.runBatch();
        } catch (RuntimeException e) {
            log.error("태깅 배치 실패: {}", e.toString());
        } finally {
            running.set(false);
        }
    }
}
