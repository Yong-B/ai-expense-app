# frontend — React SPA

루트 `CLAUDE.md`의 공통 규칙을 따르고, 이 파일은 프론트에만 해당하는 규칙을 담는다.
API 명세 원본은 `docs/DESIGN.md`다. 백엔드 API를 임의로 가정하지 않는다. 명세에 없는 API가 필요하면 먼저 묻는다.

## 스택

- React + Vite (프로젝트 생성 시점의 최신 안정 버전), JavaScript (TypeScript 사용 안 함)
- 라우팅: React Router
- HTTP: axios (인스턴스 1개, 인터셉터로 토큰 처리)
- 서버 상태: TanStack Query
- 스타일: CSS Modules (UI 라이브러리는 필요할 때 먼저 묻는다)
- 린트·포맷: ESLint + Prettier

## 명령

```bash
npm install
npm run dev      # 개발 서버 (Vite, /api는 백엔드로 프록시)
npm run lint
npm run build
```

작업을 마치면 `npm run lint`와 `npm run build`를 돌리고 결과를 보고한다.

## 폴더 구조

```text
src/
├─ api/          client.js(axios 인스턴스), auth.js, expenses.js, reports.js, chat.js
├─ auth/         AuthProvider, useAuth, ProtectedRoute
├─ pages/        LoginPage, OAuthCallbackPage, ExpensePage, ReportPage, ChatPage
├─ components/   여러 페이지에서 쓰는 UI
├─ hooks/        useExpenses 등 TanStack Query 훅
└─ utils/        금액·날짜 포맷
```

- API 호출은 `src/api/`에서만 한다. 컴포넌트에서 axios를 직접 부르지 않는다.
- 컴포넌트는 함수형 + 훅. 파일 하나에 컴포넌트 하나.

## 인증 처리

- 액세스 토큰은 메모리(AuthProvider 상태)에만 둔다. localStorage·sessionStorage에 저장하지 않는다.
- 리프레시 토큰은 HttpOnly 쿠키라 프론트에서 읽을 수 없다. axios는 `withCredentials: true`로 보낸다.
- 앱 시작 시와 401 응답 시 `POST /api/v1/auth/refresh`로 액세스 토큰을 다시 받는다. 동시에 여러 요청이 401이면 재발급은 한 번만 하고 나머지는 기다린다.
- 재발급도 실패하면 로그인 페이지로 보낸다.
- 소셜 로그인 버튼은 백엔드 `/oauth2/authorization/kakao`, `/oauth2/authorization/google`로 이동시킨다.
- `/oauth/callback` 페이지는 URL에서 토큰을 읽지 않는다. refresh를 호출해 액세스 토큰을 받는다.

## 화면별 규칙

- 지출 입력(F-02, F-03): 자연어 입력 → 파싱 결과 미리보기(수정 가능한 표) → "저장" 버튼. 미리보기 단계에서는 아무것도 저장되지 않음을 화면에 보여 준다.
- AI 호출 중에는 로딩 상태를 보여 주고 버튼을 비활성화해 중복 호출을 막는다.
- AI 에러 코드(`AI_TIMEOUT`, `AI_PARSE_FAILED`, `AI_RATE_LIMITED`)마다 안내 문구를 다르게 보여 준다. 파싱 실패 시에는 직접 입력 폼으로 전환한다.
- 금액은 `toLocaleString('ko-KR')` + "원"으로 표시한다. 계산은 하지 않고 서버 값을 그대로 쓴다.
- 리포트·챗봇 답변은 텍스트로 렌더링한다. `dangerouslySetInnerHTML`을 쓰지 않는다.

## 환경변수

- `VITE_API_BASE_URL`: 배포 시 백엔드 주소 (개발 중에는 Vite 프록시 사용)
- 비밀값은 프론트에 두지 않는다. `VITE_`로 시작하는 값은 브라우저에 그대로 노출된다.
