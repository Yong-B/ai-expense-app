# backend — Spring Boot API 서버

루트 `CLAUDE.md`의 공통 규칙을 따르고, 이 파일은 백엔드에만 해당하는 규칙을 담는다.
구조·ERD·API 원본은 `docs/DESIGN.md`다. 이 파일과 다르면 DESIGN.md가 기준이다.

## 스택

- Java 21, Spring Boot 4.2.x, Gradle (Groovy DSL)
- Spring AI 2.1.x: ChatClient, Structured Output, Tool Calling, ChatMemory(P1)
- Spring Security 7: JWT(액세스) + 리프레시 토큰, OAuth2 Client(카카오·구글)
- MySQL 8, Spring Data JPA, QueryDSL
- 테스트: JUnit 5, Mockito, Testcontainers(MySQL)
- API 문서: springdoc-openapi

## 명령

```bash
./gradlew bootRun --args='--spring.profiles.active=local'   # 실행
./gradlew test                                              # 전체 테스트
./gradlew test --tests "*ExpenseParse*"                     # 일부 테스트
./gradlew build                                             # 빌드 + 테스트
```

작업을 마치면 최소한 변경한 도메인의 테스트를 돌리고 결과를 보고한다.

## 패키지 구조 (도메인형)

```text
com.example.spendlog
├─ global
│  ├─ config      SecurityConfig, ChatClientConfig, CorsConfig, QuerydslConfig
│  ├─ security    JwtProvider, JwtAuthenticationFilter, OAuth2SuccessHandler, LoginUser
│  ├─ ai          AiCallLogAdvisor, AiException
│  └─ exception   GlobalExceptionHandler, ErrorCode, ErrorResponse
├─ auth           회원가입, 로그인, 토큰 재발급, 로그아웃, RefreshToken
├─ user
├─ category
├─ expense        controller · service · repository · dto
│  └─ ai          ExpenseParseService, ParseValidator
├─ report         ReportService, MonthlySummary
└─ chat           ChatService, ExpenseQueryTools
```

- 새 클래스는 위 위치 중 한 곳에 둔다. 새 최상위 패키지가 필요하면 먼저 묻는다.
- Controller → Service → Repository 방향만 허용한다. Controller와 Repository는 ChatClient를 쓰지 않는다.
- 엔티티를 API 응답으로 그대로 내보내지 않는다. 요청·응답은 `record` DTO로 만든다.

## 코딩 규칙

- 생성자 주입(`@RequiredArgsConstructor`), 필드 주입 금지.
- 엔티티는 `@Setter` 없이 의미 있는 메서드로 상태를 바꾼다. (`expense.update(...)`)
- 금액은 원 단위 `Long`. 날짜는 `LocalDate`, 시간대는 `Asia/Seoul`.
- 조회 서비스는 `@Transactional(readOnly = true)`.
- 목록 조회에서 연관 엔티티를 쓰면 N+1을 확인한다. (fetch join 또는 DTO 프로젝션)
- 예외는 `BusinessException(ErrorCode)`로 던지고 `GlobalExceptionHandler`에서 `{code, message}`로 응답한다.

## 인증

- 액세스 토큰: 응답 바디로 전달, 프론트는 메모리에만 보관. `Authorization: Bearer` 헤더로 받는다.
- 리프레시 토큰: `HttpOnly; Secure; SameSite` 쿠키, 경로는 `/api/v1/auth`로 제한. DB에는 해시만 저장하고 재발급 때마다 교체(rotation)한다.
- 소셜 로그인: Spring Security OAuth2 Client가 `/oauth2/authorization/{kakao|google}`을 처리한다. 성공 핸들러는 리프레시 쿠키만 심고 프론트 `/oauth/callback`으로 리다이렉트한다. URL에 토큰을 싣지 않는다.
- 사용자 식별은 항상 `@AuthenticationPrincipal LoginUser`에서 꺼낸다. 요청 파라미터의 userId를 믿지 않는다.

## Spring AI 규칙

- ChatClient 빈은 `ChatClientConfig`에서 하나만 만들고, 호출 로그 Advisor를 기본으로 붙인다.
- 프롬프트는 `src/main/resources/prompts/*.st` 파일로 둔다. 자바 문자열에 길게 쓰지 않는다.
- 파싱(F-02, F-04)
  - 프롬프트에 오늘 날짜와 카테고리 목록을 넣는다.
  - `.entity(ParseResult.class)`로 받고, `ParseValidator`로 금액 > 0, 카테고리 존재 여부, 미래 날짜 여부를 다시 검증한다.
  - 파싱 API는 저장하지 않는다.
- 리포트(F-06): 집계·증감률은 QueryDSL과 자바 코드로 계산하고 결과 DTO만 프롬프트에 넣는다. 같은 달은 저장본을 재사용한다.
- 챗봇(F-07): `@Tool` 메서드는 조회 전용. userId는 `ToolContext`로 전달한다. 저장·수정·삭제 도구를 만들지 않는다.
- AI 호출 실패는 `AI_TIMEOUT`, `AI_PARSE_FAILED`, `AI_RATE_LIMITED`로 구분한다.

## 테스트 규칙

- 단위 테스트에서 LLM은 `ChatClient`를 Mock으로 대체한다. 실제 API를 호출하는 테스트는 `@Tag("llm")`을 붙이고 기본 실행에서 제외한다.
- 집계 쿼리와 "다른 사용자 데이터가 안 보이는지"는 Testcontainers 통합 테스트로 확인한다.
- 테스트 이름은 한국어 `@DisplayName`으로 의도를 적는다.

## 설정 파일

- `application.yml`: 공통 설정, 비밀값은 `${ENV_NAME}`으로만 참조
- `application-local.yml`: 로컬 DB 등 (gitignore, 읽지 않음)
- 필요한 환경변수: `OPENAI_API_KEY`, `LLM_MODEL`, `JWT_SECRET`, `KAKAO_CLIENT_ID`, `KAKAO_CLIENT_SECRET`, `GOOGLE_CLIENT_ID`, `GOOGLE_CLIENT_SECRET`, `DB_URL`, `DB_USERNAME`, `DB_PASSWORD`, `FRONTEND_URL`
