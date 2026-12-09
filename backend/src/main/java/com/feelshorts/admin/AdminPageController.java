package com.feelshorts.admin;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

/**
 * 관리자 화면(정적 HTML 한 장). static/ 폴더에 두면 기능이 꺼져 있어도 서빙되므로, 켜져 있을 때만 이 컨트롤러가 내보낸다.
 * 인증은 {@link SecurityConfig} 의 /admin/** 체인이 건다.
 */
@Controller
@ConditionalOnProperty(prefix = "feelshorts.admin", name = "enabled", havingValue = "true")
public class AdminPageController {

    private static final Resource PAGE = new ClassPathResource("admin-ui/index.html");

    @GetMapping({"/admin", "/admin/"})
    ResponseEntity<Resource> page() {
        return ResponseEntity.ok()
                .contentType(new MediaType("text", "html", java.nio.charset.StandardCharsets.UTF_8))
                .cacheControl(CacheControl.noStore())
                .body(PAGE);
    }
}
