# 필쇼츠 프론트엔드

Next.js(App Router, TypeScript). 첫 화면에서 감정(역할)을 고르면 그 역할의 승인된 영상을 세로 스와이프로 한 개씩 넘기며 YouTube 임베드로 재생한다. 로그인·즐겨찾기·검색은 아직 없다(익명 사용).

## 실행

필요: Node 20 이상.

```powershell
cd frontend
npm install
npm run dev      # http://localhost:3000
```

피드를 보려면 백엔드가 8081 에서 떠 있어야 한다 (`backend/` 를 `./gradlew bootRun`, DB 는 `docker compose up -d`). 브라우저는 백엔드를 직접 부르지 않고 `/api/*` 를 Next.js 서버가 `BACKEND_URL`(기본 `http://localhost:8081`)로 프록시한다. 그래서 백엔드에 CORS 설정이 필요 없다. 다른 주소를 쓰려면:

```powershell
$env:BACKEND_URL = "http://localhost:9000"; npm run dev
```

프론트엔드에는 비밀값이 없다 (`.env.example` 참고).

## 명령

| 명령 | 설명 |
|---|---|
| `npm run dev` | 개발 서버 (3000) |
| `npm run build` / `npm start` | 프로덕션 빌드 / 실행 |
| `npm test` | 단위 테스트 (vitest) |
| `npm run typecheck` | 타입 검사 |

## 구조

- `src/lib/roles.ts` 역할 6개. 백엔드 `TagVocabulary.ROLES`, `docs/tag-guide.md` 와 같아야 한다 (한글 값이 곧 표시명).
- `src/lib/api.ts` `GET /api/feed` 클라이언트 (`items`, `nextCursor`, 400 의 `message` 처리).
- `src/lib/feedState.ts` 피드 상태 reducer 와 "끝에 가까워지면 다음 페이지" 판단.
- `src/lib/youtube.ts` 임베드 URL, 임베드 오류 메시지 해석.
- `src/components/Feed.tsx`, `FeedItemView.tsx` 스크롤 스냅 피드. 화면에 보이는 영상 하나만 iframe 으로 만들어 재생한다.

## 동작 메모

- 자동재생 정책 때문에 처음엔 음소거로 시작한다. 상단 "소리 켜기" 를 누르면 이후 영상도 소리가 켜진다.
- 임베드가 막힌 영상(YouTube 오류 2·5·100·101·150)은 안내를 잠깐 보여 주고 다음 영상으로 넘어간다. 임베드 iframe 의 `postMessage` 이벤트에 의존한다.
- 키보드: ↑/↓ (또는 k/j).
