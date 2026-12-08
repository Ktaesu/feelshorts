package com.feelshorts.admin;

import com.feelshorts.admin.ReviewDtos.CsrfResponse;
import com.feelshorts.admin.ReviewDtos.Page;
import com.feelshorts.admin.ReviewDtos.ReviewRequest;
import com.feelshorts.admin.ReviewDtos.VideoView;
import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/** 검수 API. 관리 기능이 켜져 있을 때만 만들어진다 (꺼져 있으면 404). 인증은 {@link SecurityConfig} 가 건다. */
@RestController
@RequestMapping("/admin/api")
@ConditionalOnProperty(prefix = "feelshorts.admin", name = "enabled", havingValue = "true")
public class ReviewController {

    private final ReviewService service;

    public ReviewController(ReviewService service) {
        this.service = service;
    }

    /** 화면이 POST 전에 받아 X-XSRF-TOKEN 헤더로 보낸다. */
    @GetMapping("/csrf")
    CsrfResponse csrf(CsrfToken token) {
        return new CsrfResponse(token.getToken());
    }

    @GetMapping("/queue/counts")
    Map<String, Long> counts() {
        return service.counts();
    }

    @GetMapping("/videos")
    Page videos(@RequestParam(defaultValue = "pending") String tab,
                @RequestParam(defaultValue = "0") int page,
                @RequestParam(defaultValue = "20") int size) {
        return service.list(tab, page, size);
    }

    @PostMapping("/videos/{id}/review")
    VideoView review(@PathVariable long id, @RequestBody ReviewRequest request) {
        return service.review(id, request.status(), request.edits());
    }

    /** 화면이 사유를 보여줄 수 있게 검증 실패 메시지를 본문에 담는다 (Boot 기본 오류 응답은 메시지를 숨긴다). */
    @ExceptionHandler(ResponseStatusException.class)
    ResponseEntity<Map<String, String>> failure(ResponseStatusException e) {
        return ResponseEntity.status(e.getStatusCode()).body(Map.of("message", String.valueOf(e.getReason())));
    }
}
