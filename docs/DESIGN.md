# 설계

## 1. 기술 스택

| 구분 | 선택 | 이유 |
| --- | --- | --- |
| 언어 | Java 21 | Spring AI 2.x 기준 권장 버전 |
| 프레임워크 | Spring Boot 4.2.x | Spring AI 2.x는 Boot 4에서만 동작 |
| AI | Spring AI 2.1.x | 공급자를 바꿔도 코드가 같음 |
| DB | MySQL 8 + JPA + QueryDSL | 월별·카테고리별 집계 |
| 인증 | Spring Security + JWT + OAuth2 Client | 프론트 분리, 카카오·구글 로그인 |
| 프론트 | React + Vite (JavaScript) | SPA, 백엔드와 분리 배포 |
| 테스트 | JUnit 5, Mockito, Testcontainers | LLM은 Mock |
| 문서 | springdoc-openapi | API 확인용 |

### LLM 공급자

| 공급자 | 판단 | 메모 |
| --- | --- | --- |
| OpenAI mini 계열 | 기본 채택 | 예제가 많고 구조화 출력·Tool Calling이 안정적 |
| Google Gemini | 대안 | 무료 사용 구간 있음, 한도 정책이 자주 바뀜 |
| Ollama | 로컬 실험용 | 소형 모델은 한국어 파싱·Tool Calling 정확도가 낮음 |

모델명은 `LLM_MODEL` 환경변수로 주입하고, 시작 시점에 OpenAI 가격 페이지에서 확인한다.

## 2. 아키텍처

```text
[React SPA] --(REST, Bearer 액세스 토큰 / 리프레시 쿠키)--> [Controller]
                                                              |
                                                          [Service] --(파싱·리포트·챗봇)--> [ChatClient] <--> [LLM]
                                                              |                                  |
                                                         [Repository] <--------- [ExpenseQueryTools] (@Tool, 조회 전용)
                                                              |
                                                          [MySQL 8]
```

- AI 호출은 Service 계층에서만 ChatClient를 통해 일어난다.
- 챗봇만 LLM → ExpenseQueryTools → Repository로 되돌아오는 경로가 있고, 이 경로는 조회만 한다.
- 패키지 구조는 `backend/CLAUDE.md`, 프론트 폴더 구조는 `frontend/CLAUDE.md`를 따른다.

## 3. 인증 설계

| 항목 | 결정 |
| --- | --- |
| 액세스 토큰 | JWT, 만료 30분, 응답 바디로 전달, 프론트 메모리 보관 |
| 리프레시 토큰 | 랜덤 문자열, 만료 14일, HttpOnly·Secure·SameSite 쿠키(Path=/api/v1/auth), DB에는 해시 저장 |
| 재발급 | `POST /api/v1/auth/refresh` 때마다 리프레시 토큰 교체(rotation). 이미 쓴 토큰이 다시 오면 해당 사용자의 토큰 전부 폐기. 감지를 위해 교체된 토큰도 `used_at`을 기록해 남김 |
| 소셜 로그인 | 카카오·구글, Spring Security OAuth2 Client |
| 계정 식별 | `(provider, provider_id)` 유니크. LOCAL은 `provider_id`에 이메일 저장. 이메일은 소셜 제공 여부가 달라 nullable |

**소셜 로그인 흐름**

1. 프론트 버튼 → 백엔드 `/oauth2/authorization/{kakao|google}`
2. 제공자 로그인·동의 → 백엔드 콜백 `/login/oauth2/code/{provider}`
3. `OAuth2SuccessHandler`: 사용자 조회 또는 생성 → 리프레시 쿠키 발급 → 프론트 `/oauth/callback`으로 리다이렉트 (URL에 토큰 없음)
4. 프론트가 `POST /api/v1/auth/refresh` 호출 → 액세스 토큰 수령

로컬 개발에서 프론트(5173)와 백엔드(8080)는 Vite 프록시로 같은 출처처럼 다룬다. 배포 시에는 같은 상위 도메인을 쓰고 CORS 허용 출처를 `FRONTEND_URL` 하나로 제한한다.

## 4. ERD

| 테이블 | 주요 컬럼 | 관계 |
| --- | --- | --- |
| users | id, email(nullable), password(nullable), nickname, provider(LOCAL/KAKAO/GOOGLE), provider_id, created_at | UK(provider, provider_id), 1:N expense |
| refresh_token | id, user_id, token_hash(UK), expires_at, used_at(nullable), created_at | N:1 users |
| category | id, name, is_default, user_id(nullable) | 기본 카테고리는 user_id NULL |
| expense | id, user_id, category_id, ai_category_id, amount(BIGINT), description, spent_at(DATE), raw_text, created_at, updated_at | N:1 users, category |
| monthly_report | id, user_id, year_month(CHAR 7), summary_json, content(TEXT), created_at | UK(user_id, year_month) |
| ai_call_log | id, user_id, feature(PARSE/REPORT/CHAT), success, latency_ms, input_tokens, output_tokens, error_message, created_at | N:1 users |

- 금액은 원 단위 `BIGINT`(`Long`).
- 인덱스: `expense(user_id, spent_at)`.
- `ai_category_id`(AI 분류)와 `category_id`(최종값)를 따로 저장해 AI 분류 정확도를 측정한다.
- `monthly_report.summary_json`에 생성 당시 집계값을 남긴다.
- 챗봇 대화 기록(P1)은 Spring AI JDBC ChatMemory 테이블을 사용, conversationId = `user-{userId}`.

## 5. Spring AI 연동

### 5-1. 자연어 파싱 + 분류 (F-02, F-04)

1. 프롬프트에 오늘 날짜(Asia/Seoul)와 사용 가능한 카테고리 목록을 넣는다.
2. `.entity(ParseResult.class)`로 record에 매핑한다.
3. `ParseValidator`: 금액 > 0, 목록에 없는 카테고리는 "기타", 미래 날짜는 오늘로 보정하거나 제외.
4. 저장하지 않고 미리보기로 반환한다. 저장은 F-03 API.

```java
public record ParsedExpense(Long amount, String description, String category, LocalDate spentAt) {}
public record ParseResult(List<ParsedExpense> expenses) {}
```

프롬프트 핵심 규칙: 문장에 없는 지출을 만들지 말 것, 금액이 없으면 제외, 카테고리는 목록 중 하나, "만원·천원"은 숫자로 변환. 구조화 출력이 깨질 때 재시도하는 `StructuredOutputValidationAdvisor`를 함께 검토한다.

### 5-2. 월간 리포트 (F-06)

1. QueryDSL로 이번 달·지난달 카테고리별 합계, 총액, 건수, 상위 지출 5건을 구한다.
2. 증감률은 자바 코드로 계산해 `MonthlySummary`에 담는다.
3. `MonthlySummary`를 JSON으로 프롬프트에 넣고 "주어진 숫자만 사용해 분석하라"고 지시한다.
4. 결과를 저장하고, 같은 달은 저장본을 반환한다. `regenerate=true`일 때만 다시 만든다.

### 5-3. 자연어 질의 챗봇 (F-07)

- 도구(조회 전용): 카테고리별 합계, 기간 총액, 금액 큰 지출, 키워드 검색.
- userId는 `ToolContext`로 전달한다.

```java
chatClient.prompt()
    .system(s -> s.text(chatPrompt).param("today", today))
    .user(question)
    .tools(expenseQueryTools)
    .toolContext(Map.of("userId", userId))
    .call()
    .content();
```

## 6. API 명세

공통 prefix `/api/v1`. 인증 필요 API는 `Authorization: Bearer {accessToken}`.

| 기능 | Method | URI | 요청 | 응답 |
| --- | --- | --- | --- | --- |
| 회원가입 | POST | /auth/signup | email, password, nickname | 201 |
| 로그인 | POST | /auth/login | email, password | 200 accessToken + 리프레시 쿠키 |
| 토큰 재발급 | POST | /auth/refresh | 리프레시 쿠키 | 200 accessToken + 새 리프레시 쿠키 |
| 로그아웃 | POST | /auth/logout | 리프레시 쿠키 | 204, 쿠키 삭제·토큰 폐기 |
| 내 정보 | GET | /users/me | - | 200 |
| 소셜 로그인 시작 | GET | /oauth2/authorization/{kakao\|google} | - | 302 (prefix 없음, Spring Security 처리) |
| 자연어 파싱 | POST | /expenses/parse | text | 200 ParsedExpense[] |
| 지출 일괄 저장 | POST | /expenses/batch | 확정된 지출 목록(+ rawText, aiCategory) | 201 |
| 월별 목록 | GET | /expenses?yearMonth=2026-12&page=0 | - | 200 Page |
| 지출 수정 | PATCH | /expenses/{id} | amount, category, spentAt, description | 200 |
| 지출 삭제 | DELETE | /expenses/{id} | - | 204 |
| 카테고리별 합계 | GET | /expenses/summary?yearMonth=2026-12 | - | 200 CategoryTotal[] |
| 카테고리 목록 | GET | /categories | - | 200 |
| 리포트 조회·생성 | POST | /reports/{yearMonth}?regenerate=false | - | 200 Report |
| 리포트 목록 | GET | /reports | - | 200 |
| 챗봇 질의 | POST | /chat | question | 200 answer |

에러 응답: `{ "code": "...", "message": "..." }`. 인증: `AUTH_EXPIRED_TOKEN`, `AUTH_INVALID_TOKEN`, `AUTH_REFRESH_REUSED`, `AUTH_LOGIN_FAILED`, `AUTH_EMAIL_DUPLICATED`. AI: `AI_TIMEOUT`, `AI_PARSE_FAILED`, `AI_RATE_LIMITED`.

## 7. 예외·비용·테스트

| 상황 | 처리 |
| --- | --- |
| LLM 응답 지연 | 타임아웃(예: 15초) 후 `AI_TIMEOUT` |
| JSON 형식 오류 | 1회 재시도 후 `AI_PARSE_FAILED`, 프론트는 직접 입력 폼으로 전환 |
| 규칙 위반 값 | `ParseValidator`에서 보정 또는 제외 |
| 공급자 429 | `AI_RATE_LIMITED` |
| 지출과 무관한 챗봇 질문 | 시스템 프롬프트에서 답변 범위 제한 |

- 비용: `ai_call_log`에 토큰 수 기록, 사용자별 일일 AI 호출 한도(예: 50회), 챗봇 질문 길이 제한(예: 300자), OpenAI 월 사용 한도 설정.
- 테스트: 검증기·집계·증감률 단위 테스트, Testcontainers로 집계 쿼리·사용자 격리 확인, 자연어 샘플 30개로 실제 모델 정확도 측정(수동, `@Tag("llm")`).

## 8. 개발 순서

1. 백엔드 프로젝트 생성, MySQL 연결, 공통 예외
2. 인증: 이메일 가입·로그인, JWT, 리프레시 토큰
3. 소셜 로그인: 카카오·구글
4. 지출 CRUD·월별 집계 (AI 없이 먼저 완성)
5. Spring AI 연결 확인
6. 자연어 파싱·분류·검증기 (F-02~F-04)
7. 월간 리포트 (F-06)
8. 챗봇 Tool Calling (F-07)
9. 프론트: 로그인·토큰 처리 → 지출 입력·목록 → 리포트 → 챗봇
10. 호출 로그·한도, 예외 보강, 테스트 정리
11. P1: 챗봇 대화 기억, 사용자 정의 카테고리
