package com.feelshorts.collect;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.stereotype.Component;

/**
 * 수동 실행 진입점. 앱을 띄우면서 한 번 수집하고 종료한다:
 * <pre>./gradlew bootRun --args="--feelshorts.collect.run-once=true --server.port=-1"</pre>
 * --server.port=-1 은 HTTP 포트를 열지 않아서, 같은 PC 에서 백엔드가 떠 있어도 포트가 부딪히지 않는다.
 * 종료 코드: 0 정상, 1 예외, 2 중간에 멈춤(쿼터 소진·연속 실패 등).
 */
@Component
@ConditionalOnProperty(prefix = "feelshorts.collect", name = "run-once", havingValue = "true")
public class CollectionRunner implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(CollectionRunner.class);

    private final CollectionService service;
    private final CollectProperties props;
    private final ConfigurableApplicationContext context;

    public CollectionRunner(CollectionService service, CollectProperties props, ConfigurableApplicationContext context) {
        this.service = service;
        this.props = props;
        this.context = context;
    }

    @Override
    public void run(ApplicationArguments args) {
        int code;
        if (props.apiKey() == null || props.apiKey().isBlank()) {
            log.error("YOUTUBE_API_KEY 가 비어 있어 수집하지 않는다");
            code = 1;
        } else {
            try {
                code = service.run().stoppedReason == null ? 0 : 2;
            } catch (RuntimeException e) {
                log.error("수동 수집 실행이 실패했다", e);
                code = 1;
            }
        }
        int exitCode = code;
        System.exit(SpringApplication.exit(context, () -> exitCode));
    }
}
