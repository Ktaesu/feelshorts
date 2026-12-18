# 필쇼츠 모바일 (React Native / Expo)

감정(역할)을 고르면 그 감정의 YouTube Shorts 를 풀스크린 세로 피드로 보여 주는 Android 앱의 첫 버전이다.
로그인·즐겨찾기·검색은 없다(익명 사용). iOS 는 이번 범위 밖이다.

- 감정 선택 → 피드. 화면 하나에 영상 하나(`FlatList` `pagingEnabled`), **활성 영상만** 직접 만든 YouTube IFrame 플레이어(`PlayerWebView`)로 재생하고 넘기면 이전 플레이어는 언마운트한다(플레이어 동시 1개).
- 소리를 켠 채로 자동재생을 시도하고, 막히면(2.5초 안에 재생이 안 시작되거나 autoplay 차단) 음소거로 재생하며 `소리 켜기` 버튼이 나타난다. 영상을 탭하면 일시정지/재생.
- 남은 영상이 3개 이하면 `nextCursor` 로 다음 페이지를 불러온다.
- 임베드 오류(삭제·비공개·퍼가기 금지 등)는 안내 후 다음 영상으로 자동으로 넘어간다.
- 로딩 / 빈 결과 / 오류(다시 시도) / 추가 로딩 실패 / 마지막 영상 상태를 처리한다.

역할 값은 백엔드 `TagVocabulary.ROLES`, `docs/tag-guide.md`, 웹 프로토타입 `frontend/` 와 같다 (`src/lib/roles.ts`).

## 실행

사전 준비: Node 22.13.0 이상의 22.x (Expo 58 요구 범위), Android Studio 에뮬레이터 또는 Android 폰, 로컬 백엔드(포트 8081).

```bash
cd mobile
npm install
npx expo start
```

터미널에서 `a` 를 누르면 에뮬레이터로 열린다. `react-native-webview` 는 Expo Go 에 포함돼 있어 Expo Go 로도 열린다.

백엔드는 저장소 루트에서 DB(`docker compose up -d`)를 띄우고 `backend/` 에서 `./gradlew bootRun` 으로 8081 에 띄운다. 승인된 영상이 없는 역할은 "아직 준비된 영상이 없어요" 가 나온다.

## API 주소

환경변수 `EXPO_PUBLIC_API_BASE_URL` 로 정한다 (`.env.example` 참고). 없으면 `http://10.0.2.2:8081` 이다.
`10.0.2.2` 는 Android **에뮬레이터**에서 호스트 PC 의 localhost 를 가리키는 주소다.

실제 폰에서 개발할 때:

1. 폰과 PC 를 같은 Wi-Fi 에 둔다.
2. PC 의 LAN 주소를 확인한다 (`ipconfig` 의 IPv4 주소, 예: `192.168.0.10`).
3. `mobile/.env.local` 에 적는다 (`.env*.local` 은 git 에서 제외된다).
   ```
   EXPO_PUBLIC_API_BASE_URL=http://192.168.0.10:8081
   ```
4. `npx expo start -c` 로 캐시를 지우고 다시 시작한다. Windows 방화벽이 8081 인바운드를 막고 있으면 허용해야 한다.

앱에 비밀값을 넣지 않는다. `EXPO_PUBLIC_` 변수는 번들에 그대로 들어간다.
개발 중에는 HTTP(cleartext) 로 접속하지만, 릴리스 빌드는 Android 기본 정책상 HTTP 가 막히므로 배포 전에 HTTPS 서버가 필요하다.

## 검증

```bash
npm run typecheck          # tsc --noEmit
npm test                   # jest (API 클라이언트, 활성 인덱스, 임베드 오류, 피드 상태, 역할 값)
npx expo export --platform android   # 번들 검증
```

CI: `.github/workflows/mobile-ci.yml` (`mobile/**` 변경 시 typecheck, 테스트, 번들 export).

## 구조

```
App.tsx                        화면 전환 (감정 선택 ↔ 피드), 라우터 없음
src/config.ts                  API 주소, 페이지 크기
src/lib/api.ts                 GET /api/feed 클라이언트 (오류·취소·시간초과 처리)
src/lib/feedState.ts           피드 리듀서, 다음 페이지 판단
src/lib/activeIndex.ts         onViewableItemsChanged → 활성 인덱스
src/lib/embedError.ts          플레이어 오류 해석
src/screens/                   RoleSelectScreen, FeedScreen
src/components/FeedItemView.tsx  활성일 때만 플레이어 마운트
```

## 알려진 한계

- 플레이어는 `react-native-webview` 에 YouTube IFrame Player API 페이지를 직접 넣어 만든다(`src/lib/playerHtml.ts`). `react-native-youtube-iframe` 은 래퍼 페이지가 16:9 고정이라 세로 영상이 작게 나오고 자동재생이 안 돼서 쓰지 않는다.
- YouTube 는 임베드 페이지의 Referer 로 앱을 식별한다. 그래서 WebView 의 `baseUrl` 을 앱 ID 도메인(`https://com.feelshorts.app/`)으로 둔다. `www.youtube.com` 으로 두면 전 영상이 오류 152/153 으로 막힌다. 오류가 나면 안내에 코드가 붙고, 개발 중에는 Metro 로그에 `[player …]` 디버그가 찍힌다.
- 실기기 자동재생·소리·스와이프 동작은 기기별로 확인이 필요하다 (PR 설명 참고).
