/**
 * API 주소. 개발 기본값은 Android 에뮬레이터에서 호스트 PC 를 가리키는 10.0.2.2 (백엔드 로컬 포트 8081).
 * 실제 폰에서는 `EXPO_PUBLIC_API_BASE_URL=http://<PC의 LAN 주소>:8081` 로 바꾼다 (mobile/README.md 참고).
 * 비밀값은 넣지 않는다. EXPO_PUBLIC_ 변수는 번들에 그대로 들어간다.
 */
export const DEFAULT_API_BASE_URL = "http://10.0.2.2:8081";

export const API_BASE_URL: string = (process.env.EXPO_PUBLIC_API_BASE_URL?.trim() || DEFAULT_API_BASE_URL).replace(/\/+$/, "");

export const PAGE_SIZE = 10;
