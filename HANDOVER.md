# HANDOVER: 필쇼츠 (Feelshorts)

마지막 업데이트: 2026-11-28

## 한 줄 요약

지금 기분에 맞는 유튜브 쇼츠를 보여주는 웹앱. **기획과 클릭 프로토타입까지 끝났고, 실제 개발(1주차)은 아직 시작 전**이다.

## 위치

| 항목 | 위치 |
|---|---|
| GitHub 저장소 (Public) | https://github.com/Ktaesu/feelshorts |
| 로컬 프로젝트 | `C:\새 폴더\feelshorts` |
| 프로토타입 (저장소 안) | `docs/prototype/index.html` (브라우저로 열기) |
| 프로토타입 아티팩트 (비공개) | https://claude.ai/artifact/31KCsvoDGPTxoSG9FfYcwC (예전 이름 "쉼표"로 남아 있음) |
| 프로토타입 원본 | `C:\새 폴더\mood-shorts-prototype\index.html` (이름 "쉼표" 버전) |

## 지금까지 결정한 것

### 주제를 고른 과정
- 검토했다가 뺀 주제: 정보처리기사 공부 앱(AI로 바로 물어볼 수 있어서 차별점 약함), 성경 주제별 발표 자료 도구(종교 쪽은 제외하기로 함), 고령자용 AI 도우미.
- 최종 선택: **기분 맞춤 쇼츠 큐레이션 앱**. 비슷한 서비스를 찾아보니 음악 위주의 해커톤 프로젝트(Moodify, Emo Music 등)나 마음 관리 앱(데일리모지 등)만 있었고, 실제 쇼츠를 상황별로 골라주는 앱은 없었다.

### 제품 원칙
1. **입력 최소화**: 쇼츠 사용자는 귀찮은 걸 싫어한다. 온보딩 폼(나이, 성별, 직종)은 없다. 게스트로 바로 시작하고, 로그인은 저장할 때만 Google OAuth로 한다.
2. **행동으로 학습**: 건너뜀(2초 미만), 끝까지 봄, 다시 봄, 시청 시간대를 신호로 쓴다.
3. **앱이 먼저 묻기**: 패턴이 보이면 피드 중간에 AI 체크인 카드("요즘 지치셨어요?")를 띄운다.
4. **점진적 프로필**: 필요한 정보는 맥락이 생길 때 질문 하나씩 묻는다(예: 공부 영상을 2개 끝까지 보면 "시험 준비 중이세요?").
5. **유튜브와 같은 경쟁을 하지 않기**: 그냥 인기 쇼츠만 보여주지 않는다. 피드에는 감정 태그가 붙은 영상만 들어간다.
6. **안전**: 위기 표현이 감지되면 영상 대신 109와 1577-0199를 먼저 안내한다. 의료 서비스가 아니라는 고지를 넣는다.
7. **새벽 모드**: 자정이 지나면 무한 스크롤을 멈춘다("이제 쉬어도 괜찮아요").

### 기분 카테고리 (5개)
울고 싶어, 우울해, 공부 자극, 누군가 걱정돼, 번아웃.
기분마다 영상 3~4개를 **공감 → 위로 → 회복** 순서로 보여주고(공부 자극은 시작 → 집중 → 실천), 끝나면 기분 5단계 체크와 작은 행동 제안을 한다.

### 영상 태그 (6개)
공감, 위로, 휴식, 웃음, 동기부여, 공부(하위 태그). 관계, 번아웃 같은 하위 태그도 있다.

### 기술 스택
- 사용자는 **Java**를 쓴다. 처음엔 Supabase와 Python 스크립트를 가정했지만, Java 기반으로 바꿨다.
- 프론트: Next.js + TypeScript + Tailwind (세로 스와이프 UI 때문에 React 계열로 결정)
- 백엔드: Spring Boot + Gradle, Spring Security OAuth2 Client(Google 로그인), Spring Data JPA, PostgreSQL
- 영상 수집·태깅: Spring Boot 스케줄러(`@Scheduled`)로 처리 (Python 쓰지 않음)
- AI: Claude API, Anthropic Java SDK
- 영상: YouTube Data API + IFrame Player API
- 배포: 프론트는 Vercel, 백엔드와 DB는 미정
- 폴더 구조(예정): `frontend/`(Next.js), `backend/`(Spring Boot), `docs/`

### 핵심 테이블 초안
- `videos`: id, youtube_id, title, channel, duration, tags[], sub_tags[], tagged_at
- `signals`: user_or_guest_id, video_id, kind(skip/partial/complete/helped), watched_sec, created_at
- `mood_sessions`: user_id, mood, input_text, before, after, action_done, created_at
- `saves`: user_id, video_id

## 진행 상황

| 항목 | 상태 |
|---|---|
| 주제 선정, 경쟁 서비스 조사 | 완료 |
| 기능 범위 (P0/P1/P2) | 완료 (README에 정리) |
| 8주 일정 | 완료 (README에 정리) |
| 클릭 프로토타입 | 완료. AI 분석은 키워드로 흉내만 냄 |
| GitHub 저장소 생성, 첫 커밋 | 완료 (`cd7ae04`) |
| 스택을 Java(Spring Boot)로 변경, `.gitignore`와 README 반영 | 완료 |
| 1주차: Spring Boot 셋업, 영상 수집·감정 태깅 배치 | **시작 전** |
| Next.js 프로젝트 셋업 (2주차) | 시작 전 |

## 다음에 할 일

1. Google Cloud에서 YouTube Data API 키를 발급받는다.
2. Anthropic Console에서 Claude API 키를 발급받는다.
3. 두 키를 `.env`나 `application-local.yml`에 넣는다(둘 다 `.gitignore`로 막혀 있음). 공개 저장소이므로 키를 절대 커밋하지 않는다.
4. 감정 태그 기준표를 만든다(태그마다 "이런 영상" 예시 3개).
5. 1주차 작업: `backend/`에 Spring Boot(Gradle) 프로젝트를 만들고 PostgreSQL을 연결한다. 그다음 영상 수집·태깅 배치로 태그 붙은 영상 200개 이상을 DB에 넣는다.

## 주의할 점

- **YouTube API 할당량**: 하루 10,000유닛이고 검색 1회에 100유닛이 든다. 실시간 검색은 하지 않고, 미리 모은 영상 풀에서만 추천한다. 인기 차트(`videos.list chart=mostPopular regionCode=KR`)는 1유닛이라 많이 쓴다.
- 영상을 수집할 때 `status.embeddable`이 false인 영상은 거른다. 다운로드나 재업로드는 약관 위반이다.
- 영상 감정 태깅은 영상마다 한 번만 하고 결과를 DB에 저장해서 Claude API 비용을 아낀다.
- 만 14세 미만은 법정대리인 동의가 필요하므로 가입할 때 만 14세 이상 확인을 넣는다. 출시 전에 정확한 요건을 다시 확인한다.
- 감정 기록은 민감한 정보다. 수집 항목을 최소화하고 개인정보 처리방침을 쓴다.

## 남은 작은 일

- 빌드 도구는 Gradle로 가정했다(Maven인지 아직 확인 안 함).
- 백엔드와 DB를 어디에 배포할지 정해야 한다.

- 프로토타입 아티팩트의 이름이 아직 "쉼표"다. 저장소 안 사본은 "필쇼츠"로 바꿨다.
- 저장소에 LICENSE 파일이 없다. 포트폴리오로 공개할 거면 추가를 검토한다.
