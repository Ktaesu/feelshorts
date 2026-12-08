package com.feelshorts.tagging;

import java.time.Clock;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(TaggingProperties.class)
public class TaggingConfig {

    @Bean
    @ConditionalOnMissingBean
    Clock clock() {
        return Clock.systemUTC();
    }

    @Bean
    @ConditionalOnMissingBean
    Sleeper sleeper() {
        return duration -> Thread.sleep(duration);
    }

    /** 스케줄링은 배치를 켰을 때만 활성화한다 (feelshorts.tagging.enabled=true). 기본은 꺼짐. */
    @Configuration(proxyBeanMethods = false)
    @EnableScheduling
    @ConditionalOnProperty(prefix = "feelshorts.tagging", name = "enabled", havingValue = "true")
    static class SchedulingConfig {
    }
}
