package com.feelshorts.feed;

import com.feelshorts.feed.FeedDtos.FeedPage;
import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/** 공개 피드 API. 인증이 필요 없다 (기본 보안 체인이 /api/** 를 열어 둔다). */
@RestController
@RequestMapping("/api")
public class FeedController {

    private final FeedService service;

    public FeedController(FeedService service) {
        this.service = service;
    }

    @GetMapping("/feed")
    FeedPage feed(@RequestParam String role,
                  @RequestParam(defaultValue = "" + FeedService.DEFAULT_SIZE) int size,
                  @RequestParam(required = false) String cursor) {
        return service.page(role, size, cursor);
    }

    @ExceptionHandler(ResponseStatusException.class)
    ResponseEntity<Map<String, String>> failure(ResponseStatusException e) {
        return ResponseEntity.status(e.getStatusCode()).body(Map.of("message", String.valueOf(e.getReason())));
    }

    /** size 가 숫자가 아니거나 role 이 없을 때도 같은 형태의 400 으로 답한다. */
    @ExceptionHandler({org.springframework.web.method.annotation.MethodArgumentTypeMismatchException.class,
            org.springframework.web.bind.MissingServletRequestParameterException.class})
    ResponseEntity<Map<String, String>> badParam(Exception e) {
        return ResponseEntity.badRequest().body(Map.of("message", "요청 파라미터가 올바르지 않다 (role 필수, size 는 정수)"));
    }
}
