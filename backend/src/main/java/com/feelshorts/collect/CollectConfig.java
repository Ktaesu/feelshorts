package com.feelshorts.collect;

import java.time.Clock;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import tools.jackson.databind.json.JsonMapper;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(CollectProperties.class)
@EnableScheduling
public class CollectConfig {

    @Bean
    @ConditionalOnMissingBean
    Clock clock() {
        return Clock.systemUTC();
    }

    @Bean
    @ConditionalOnMissingBean(CollectSleeper.class)
    CollectSleeper collectSleeper() {
        return d -> Thread.sleep(d);
    }

    @Bean
    @ConditionalOnMissingBean(YouTubeApi.class)
    YouTubeApi youTubeApi(CollectProperties props, QuotaLedger ledger, CollectSleeper sleeper) {
        return new HttpYouTubeApi(props, ledger, sleeper, JsonMapper.builder().build());
    }
}
