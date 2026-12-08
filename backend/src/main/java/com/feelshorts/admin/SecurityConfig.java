package com.feelshorts.admin;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.provisioning.InMemoryUserDetailsManager;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.web.csrf.CsrfTokenRequestAttributeHandler;

/**
 * 보안 설정. 관리자 화면(/admin/**)만 HTTP Basic + CSRF 로 보호하고, 나머지 경로는 지금은 열어 둔다
 * (공개 API 는 아직 없다. 5주차 OAuth2 로그인을 넣을 때 다시 설계한다).
 * 관리 기능이 꺼져 있으면(기본) 관리자 체인과 컨트롤러가 아예 만들어지지 않아 /admin/** 은 404 이다.
 */
@Configuration
@EnableWebSecurity
@EnableConfigurationProperties(AdminProperties.class)
public class SecurityConfig {

    /** 관리자 체인. 비밀번호는 환경변수에서 받아 BCrypt 로 해시해 메모리에만 둔다 (DB 에 계정 테이블은 없다). */
    @Bean
    @Order(1)
    @ConditionalOnProperty(prefix = "feelshorts.admin", name = "enabled", havingValue = "true")
    SecurityFilterChain adminChain(HttpSecurity http) {
        http
                .securityMatcher("/admin/**")
                .authorizeHttpRequests(auth -> auth.anyRequest().authenticated())
                .httpBasic(Customizer.withDefaults())
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                // Basic 은 브라우저가 자격 증명을 자동으로 보내므로 CSRF 보호를 끄지 않는다.
                // 화면은 /admin/api/csrf 에서 받은 토큰을 X-XSRF-TOKEN 헤더로 보낸다.
                .csrf(csrf -> csrf
                        .csrfTokenRepository(CookieCsrfTokenRepository.withHttpOnlyFalse())
                        .csrfTokenRequestHandler(new CsrfTokenRequestAttributeHandler()));
        return http.build();
    }

    /** 나머지 경로. 이 체인이 없으면 Boot 기본값이 모든 경로를 잠근다. */
    @Bean
    @Order(2)
    SecurityFilterChain defaultChain(HttpSecurity http) {
        http
                .authorizeHttpRequests(auth -> auth.anyRequest().permitAll())
                .csrf(csrf -> csrf.disable());
        return http.build();
    }

    @Bean
    PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    /** 관리 기능이 꺼져 있으면 사용자가 없는 빈 저장소다 (Boot 가 임시 비밀번호를 만들어 로그에 찍는 것을 막는다). */
    @Bean
    InMemoryUserDetailsManager userDetailsService(AdminProperties admin, PasswordEncoder encoder) {
        if (!admin.enabled()) {
            return new InMemoryUserDetailsManager();
        }
        return new InMemoryUserDetailsManager(User.withUsername(admin.username())
                .password(encoder.encode(admin.password()))
                .roles("ADMIN")
                .build());
    }
}
