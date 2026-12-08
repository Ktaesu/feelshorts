package com.feelshorts.admin;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * 관리자(검수) 기능 설정 (feelshorts.admin.*).
 *
 * @param enabled  true 일 때만 /admin/** 이 열린다. 기본 꺼짐
 * @param username 관리자 아이디 (기본 admin)
 * @param password 환경변수 ADMIN_PASSWORD 에서 온다. 켜져 있으면 16자 이상이어야 기동한다. 값은 로그와 toString 에 찍지 않는다
 */
@ConfigurationProperties("feelshorts.admin")
public record AdminProperties(
        @DefaultValue("false") boolean enabled,
        @DefaultValue("admin") String username,
        String password) {

    public static final int MIN_PASSWORD_LENGTH = 16;

    public AdminProperties {
        if (enabled && (password == null || password.length() < MIN_PASSWORD_LENGTH)) {
            throw new IllegalStateException("feelshorts.admin.enabled=true 이면 ADMIN_PASSWORD 가 "
                    + MIN_PASSWORD_LENGTH + "자 이상이어야 한다");
        }
    }

    @Override
    public String toString() {
        return "AdminProperties[enabled=" + enabled + ", username=" + username + ", password=***]";
    }
}
