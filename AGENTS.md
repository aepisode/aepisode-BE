# Aepisode Backend — AI Development Guidelines

Aepisode Backend 프로젝트에서 작업하는 AI Coding Agent를 위한 공통 개발 지침이다.
모든 AI Agent는 작업 전 본 문서를 확인하고 프로젝트의 아키텍처와 개발 컨벤션을 준수한다.

## 1. Project Overview

Aepisode(애피소드)는 4~7세 아이의 실제 일상과 육아 고민을 바탕으로
AI 맞춤형 인터랙티브 동화를 생성하고 부모와 아이의 소통을 돕는 서비스다.

### Core Features

- AI 맞춤형 동화 생성
- 사용자 선택에 따른 인터랙티브 동화
- 부모 피드백
- 동화 공유 피드
- 1:1 채팅

### Development Goals

- 제한된 개발 기간 내 안정적인 MVP 구현
- 실제 서비스 출시를 고려한 데이터 정합성 및 안정성 확보
- 기능별 모듈 분리를 통한 유지보수성 및 확장성 확보
- 외부 AI 호출을 고려한 안정적인 비동기 처리

## 2. Tech Stack

| Category | Technology |
| --- | --- |
| Language | Java 21 LTS |
| Framework | Spring Boot 4.1.0 |
| ORM | Spring Data JPA |
| Database | PostgreSQL 18 |
| LLM | GPT (OpenAI API) |
| AI Integration | Spring AI |
| Image Generation | External Image Generation API |
| Text-to-Speech | External TTS API |
| Message Queue | AWS SQS |
| Object Storage | AWS S3 |
| Infrastructure | AWS EC2 |
| Container | Docker, Docker Compose |
| CI/CD | GitHub Actions |
| DB Migration | Flyway |
| IaC | Terraform |
| Deployment | Nginx Blue-Green Deployment |

- 실제 의존성 및 버전은 프로젝트의 빌드 설정을 확인한다.
- 기존 의존성과 기술 스택을 우선 활용한다.
- 외부 AI 모델의 세부 버전 및 설정은 프로젝트 설정을 따른다.

## 3. Architecture

### Modular Monolith + Async Worker Architecture

기능별 모듈 분리를 통해 유지보수성을 확보하고,
AI 동화 생성과 같은 장시간 작업은 별도의 Worker에서 비동기적으로 처리한다.

### Architecture Principles

- 기존 도메인별 패키지 구조와 계층별 책임을 준수한다.
- 신규 기능은 기존 도메인의 구현 방식을 우선 참고한다.
- 도메인 간 불필요한 결합과 순환 의존성을 방지한다.
- 다른 도메인의 내부 구현에 직접 의존하는 코드를 지양한다.
- 무분별한 공통화 및 과도한 추상화를 지양한다.

### Package Structure

기본 패키지는 `org.sopt.aepisode`이며, 도메인별 패키지 구조를 사용한다.
각 도메인 내부는 역할에 따라 계층을 분리한다.

```text
org.sopt.aepisode
├── AepisodeApplication.java
├── global
│   ├── config
│   ├── entity
│   ├── response
│   └── exception
└── {domain}
    ├── controller
    ├── service
    ├── repository
    ├── domain
    └── dto
```

#### Global

| Package | Responsibility |
| --- | --- |
| `global/config` | JPA Auditing 등 공통 설정 |
| `global/entity` | 생성 및 수정 시각을 관리하는 공통 엔티티 BaseTimeEntity |
| `global/response` | 공통 응답 객체 BaseResponse |
| `global/exception` | 에러 코드, 공통 예외, GlobalExceptionHandler |

#### Domain

| Package | Responsibility |
| --- | --- |
| `controller` | HTTP 요청 수신 및 응답 반환 |
| `service` | 비즈니스 로직 및 처리 흐름 관리 |
| `repository` | 데이터베이스 저장 및 조회 |
| `domain` | 도메인 엔티티 및 관련 Enum |
| `dto` | API 요청 및 응답 객체 |
| `exception` | 도메인별 `ErrorCode` 구현체와 해당 도메인 전용 예외 |

#### Package Rules

- 신규 도메인은 상세 기획이 확정된 후 추가한다.
- 필요한 패키지는 실제 코드 작성 시 생성한다.
- Controller에 비즈니스 로직을 작성하지 않는다.
- 다른 도메인의 Repository에 직접 접근하는 것을 지양한다.
- 특정 도메인에 종속된 코드는 해당 도메인 내부에서 관리한다.
- 여러 도메인이 공유하는 코드만 global 영역에 배치한다.
- 기존 공통 구현을 확인하고 동일한 역할의 클래스를 중복 생성하지 않는다.

### Async Worker

- API 요청 처리와 실제 생성 작업의 책임을 분리한다.
- 비동기 작업의 처리 상태와 데이터 정합성을 유지한다.
- SQS 메시지의 중복 전달을 고려하여 멱등성을 확보한다.
- 실패, 재시도, Timeout 및 DLQ 처리 시나리오를 고려한다.
- DB 상태 변경과 메시지 발행 사이의 실패 가능성을 검토한다.
- 재시도 정책 및 작업 상태 전이는 확정된 서비스 정책을 따른다.
- 동일한 작업이 중복 실행되더라도 이미 완료된 결과를 불필요하게 재생성하지 않는다.
- 가능한 경우 실패한 단계만 재처리하여 외부 AI API 호출 비용을 최소화한다.
- 재시도 가능한 일시적 오류와 재시도해도 해결되지 않는 오류를 구분한다.
- 무제한 재시도 및 종료 조건이 없는 반복 처리를 허용하지 않는다.
- 동화 생성 완료 상태는 필요한 결과물의 저장 및 검증이 완료된 이후에 반영한다.
- 외부 API 호출 성공 후 DB 저장에 실패하는 경우를 고려한다.

### Dependency Rules

- Controller에서 Repository에 직접 접근하지 않는다.
- Repository에서 Service 및 Controller를 참조하지 않는다.
- Domain 계층에서 Controller 및 API 요청·응답 DTO를 참조하지 않는다.
- 다른 도메인의 데이터가 필요한 경우 해당 도메인이 공개한 Service 또는 인터페이스를 통해 접근한다.
- 도메인 간 순환 참조를 허용하지 않는다.
- 순환 참조 해결을 목적으로 @Lazy 등을 임의로 적용하지 않는다.
- 특정 도메인에 종속된 로직을 편의상 global 영역으로 이동하지 않는다.
- 아키텍처 테스트가 존재하는 경우 해당 테스트를 준수한다.

## 4. Code Convention

### Naming Convention

| Target | Convention | Example |
| --- | --- | --- |
| Class | PascalCase | UserRepository |
| Method | camelCase | getUserInfo() |
| Variable | camelCase | userName |
| Constant | UPPER_SNAKE_CASE | MAX_RETRY_COUNT |
| Package | lowercase | org.sopt.aepisode |

### General Rules

- 기존 프로젝트의 코드 스타일과 포맷을 유지한다.
- 클래스, 메서드, 변수의 이름은 역할과 의도를 명확하게 표현한다.
- 클래스와 메서드는 명확한 책임을 갖도록 작성한다.
- 불필요한 축약어, 매직 넘버, 중복 코드 및 불필요한 주석을 지양한다.
- 주석이 필요한 경우 구현 의도와 설계 이유를 중심으로 작성한다.

### Resources

| Path | Description |
| --- | --- |
| `src/main/resources/application.yaml` | 공통 설정 및 기본 프로필(local) |
| `src/main/resources/application-local.yaml` | 로컬 개발 환경 설정 |
| `src/main/resources/application-dev.yaml` | 배포 서버 환경 설정 |
| `src/main/resources/db/migration/` | Flyway Migration SQL |
| `src/test/resources/application-test.yaml` | 테스트용 DB 설정 |

- 공통 설정과 환경별 설정을 분리한다.
- 로컬 환경에서는 compose.yaml의 PostgreSQL을 활용한다.
- 배포 서버의 DB 접속 정보 및 민감정보는 환경 변수로 주입한다.
- Flyway Migration 파일은 `V{버전}__{설명}.sql` 형식을 따른다.
- 기존 설정 파일의 구조 및 네이밍 규칙을 유지한다.

## 5. API & Exception Handling

### API Contract

- API 구현 전 관련 기획 문서, API 명세 및 기존 구현을 확인한다.
- 명세에 정의된 HTTP Method, URL, 필드명, 데이터 타입 및 필수 여부를 준수한다.
- 요청 및 응답 DTO와 Entity의 책임을 분리한다.
- Entity를 외부 API 응답에 직접 노출하지 않는다.
- 입력값의 유효성과 사용자 접근 권한을 검증한다.
- null, 빈 문자열, 빈 배열의 의미를 구분하고 기존 명세를 따른다.
- 날짜 및 시간 데이터는 프로젝트에서 정한 형식과 타임존을 따른다.
- 기존 응답 필드명, Enum 값, HTTP 상태 코드 및 에러 코드를 임의로 변경하지 않는다.
- API 계약 변경 시 기존 클라이언트와의 호환성 및 영향 범위를 검토한다.
- 구현 내용과 API 명세가 일치하지 않는 경우 차이점을 보고한다.

### API Response

- 성공 응답은 데이터가 있으면 `BaseResponse.success(data)`, 없으면 `BaseResponse.success()`를 사용한다.
- 응답 JSON의 최상위 필드는 `success`, `data`, `error`다.
- Java의 `isSuccess`는 JSON에서 `success`로 직렬화한다.
- 실패 응답은 `BaseResponse.failure(...)`로 생성한다.
- `error.code`는 클라이언트 분기용 코드, `error.message`는 기본 메시지, `error.errorMessage`는 선택적인 상세 사유다.

### 에러 코드

- `CommonErrorCode`에는 여러 도메인이 함께 사용하는 범용 에러만 정의한다.
- 공통 에러 코드는 `COMMON_{HTTP 상태}_{순번}` 형식으로 작성한다.
  - 예: `COMMON_400_002` (`INVALID_INPUT`)
- 도메인 에러는 각 도메인의 `exception` 패키지에서 `ErrorCode` 인터페이스를 구현하는 `{Domain}ErrorCode` enum으로 관리한다.
- 도메인 에러 코드는 `{도메인}_{HTTP 상태}_{순번}` 형식으로 작성한다.
  - 예: `STORY_404_001`
- 도메인명은 영문 대문자, HTTP 상태 및 순번은 각각 세 자리 숫자로 작성한다.
- 동일한 도메인과 HTTP 상태 조합에서 순번을 중복 사용하지 않는다.
- 신규 에러 코드 추가 전 기존 코드를 확인하고 동일한 의미의 코드는 재사용한다.
- 기존 에러 코드를 임의로 변경하거나 다른 의미로 재사용하지 않는다.
- Controller 및 Service에 에러 코드와 에러 메시지를 하드코딩하지 않는다.
- 클라이언트의 에러 분기 처리는 메시지 대신 에러 코드를 기준으로 한다.

### Exception Handling

- 비즈니스 규칙 위반 시 해당 에러 코드를 담아 `BusinessException`을 던진다. 컨트롤러마다 실패 응답을 직접 조립하지 않는다.
- `GlobalExceptionHandler`에서 `ErrorCode.getHttpStatus()`를 실제 HTTP 응답 상태로 사용하고, `ErrorCode.getCode()`를 응답 본문의 `error.code`에 설정한다.
- 입력값 검증 실패는 400, 컨트롤러 반환값 검증 실패는 500으로 구분한다.
- 요청 DTO의 검증 애노테이션에는 `message` 속성을 명시하고 검증 대상 항목과 실패 사유를 한글로 작성한다.
    - 예: `@NotBlank(message = "아이 이름을 입력해 주세요.")`
- 검증 메시지에 원본 입력값 및 민감정보를 노출하지 않는다.
- 요청 경로 없음(404), 지원하지 않는 메서드(405), 지원하지 않는 미디어 타입(415)은 기존 핸들러를 활용한다. 405와 415는 Spring이 제공하는 응답 헤더를 유지한다.
- 외부 API 오류와 내부 비즈니스 오류를 구분한다. 예상하지 못한 예외는 `COMMON_500_000`으로 응답한다.
- 예외를 무시하지 않는다. 응답에 내부 예외 메시지나 스택 트레이스를 노출하지 않고, 로그에도 인증 정보나 아동 개인정보, 육아 고민 원문을 남기지 않는다.

## 6. Database & JPA

### Database

- 데이터 모델 변경 전 기존 ERD와 Entity 관계를 확인한다.
- 데이터 정합성, 무결성 및 동시성 문제를 고려한다.
- 조회 패턴과 데이터 규모를 고려하여 인덱스를 검토한다.

### Spring Data JPA

- N+1 문제와 불필요한 데이터 조회를 방지한다.
- 영속성 컨텍스트와 지연 로딩의 동작 범위를 고려한다.
- 연관관계 및 Cascade 설정이 데이터에 미치는 영향을 확인한다.
- 대량 데이터 조회 시 페이지네이션을 고려한다.
- 기존 Repository 및 쿼리 작성 방식을 따른다.

### Transaction

- 트랜잭션의 범위와 책임을 명확하게 설정한다.
- 조회 작업과 데이터 변경 작업의 특성을 구분한다.
- 외부 네트워크 호출로 인해 DB 트랜잭션이 장시간 유지되지 않도록 한다.
- 예외 발생 시 롤백 동작과 데이터 정합성을 확인한다.

### Flyway

- DB 스키마 변경은 Flyway Migration을 통해 관리한다.
- 기존 Migration 파일의 네이밍 및 버전 규칙을 따른다.
- 공유 환경에 적용된 Versioned Migration 파일은 수정하지 않는다.
- 스키마 변경이 필요한 경우 새로운 Migration을 추가한다.
- 기존 데이터와 Blue-Green 배포 환경의 버전 호환성을 고려한다.

## 7. External AI Integration

### General Rules

- 기존 Spring AI 연동 구조를 따른다.
- 외부 AI 공급자에 대한 의존성이 도메인 전체에 확산되지 않도록 한다.
- 프롬프트 변경 시 기존 생성 결과 및 서비스 동작에 미치는 영향을 검토한다.
- AI 응답의 필수 필드, 형식 및 유효성을 검증한다.
- 불필요한 API 호출과 중복 과금을 방지한다.

### Reliability

다음 실패 시나리오를 고려한다.

- 외부 API Timeout 및 Rate Limit
- 응답 형식 오류 및 데이터 누락
- 동화, 이미지 및 음성 생성 실패
- 동일 요청의 중복 처리
- 재시도로 인한 중복 과금

### Content Safety

- 아동 대상 서비스의 특성을 고려한다.
- 생성 콘텐츠의 안전성과 서비스 정책 준수 여부를 검토한다.
- 외부 AI 요청에 불필요한 개인정보를 포함하지 않는다.
- 미확정 콘텐츠 정책을 임의로 정의하지 않는다.

### AI Output Validation

- 외부 AI의 생성 결과를 신뢰할 수 없는 입력으로 간주한다.
- AI 응답을 DB에 저장하거나 클라이언트에 전달하기 전 유효성을 검증한다.
- JSON Schema 또는 사전에 정의된 DTO를 기반으로 응답 구조를 검증한다.
- 동화의 장면 순서, 선택지와 분기의 연결 관계 및 필수 데이터 누락 여부를 검증한다.
- AI가 생성한 식별자, URL 및 외부 리소스 경로를 검증 없이 사용하지 않는다.
- 사용자 입력에 포함된 지시문이 시스템 프롬프트 및 서비스 정책을 변경하지 않도록 한다.
- 검증에 실패한 AI 응답을 정상적인 생성 결과로 처리하지 않는다.

## 8. Testing

- 신규 기능 및 비즈니스 로직 변경 시 관련 테스트를 작성한다.
- 버그 수정 시 재발을 방지할 수 있는 회귀 테스트를 작성한다.
- 기존 프로젝트의 테스트 구조와 네이밍 규칙을 준수한다.
- 테스트 간 독립성을 유지한다.
- 일반적인 자동화 테스트에서는 외부 API를 Mock, Stub, Fake 등으로 대체한다.
- 실제 과금이 발생하는 API 호출은 명시적으로 허용된 경우에만 수행한다.

### Test Scenarios

작업과 관련된 다음 시나리오를 검토한다.

- 정상적인 요청 및 응답
- 예외 처리 변경 시 HTTP 상태, `success`, `error.code`, `error.message`, 상세 사유 유무 및 필수 응답 헤더 검증
- 잘못된 입력값 및 경계 조건
- 존재하지 않는 데이터
- 접근 권한이 없는 데이터
- 중복 요청 및 동시성 문제
- 외부 API 실패
- 비동기 작업 실패 및 재처리
- 기존 기능에 대한 회귀 오류

## 9. Git Convention

### Branch Strategy

Git Flow 기반의 브랜치 전략을 사용한다.

| Branch | Purpose |
| --- | --- |
| `main` | 배포 브랜치 |
| `develop` | 개발 통합 브랜치 |
| `{type}/#{issue-number}` | 개별 작업 브랜치 |

- 작업 시작 전 관련 Issue를 확인하고, 존재하지 않는 경우 사용자에게 Issue 생성을 제안한다.
- 최신 develop 브랜치를 기준으로 작업 브랜치를 생성한다.
- 작업 브랜치는 PR을 통해 develop 브랜치에 병합한다.
- 릴리즈 시점에 develop 브랜치를 main 브랜치에 병합한다.
- main 및 develop 브랜치에 직접 Push하지 않는다.

#### Branch Examples

```text
feat/#1
fix/#2
chore/#3
docs/#12
```

### Commit Convention

커밋 메시지는 다음 형식을 따른다.

```text
{type}: {작업 내용} (#{이슈번호})
```

| Type | Description |
| --- | --- |
| `feat` | 새로운 기능 추가 |
| `fix` | 버그 수정 |
| `docs` | 문서 작성 및 수정 |
| `style` | 코드 동작에 영향을 주지 않는 포맷 수정 |
| `refactor` | 코드 리팩토링 |
| `test` | 테스트 코드 추가 및 수정 |
| `chore` | 의존성, 설정 파일 등 기타 수정 |
| `design` | UI 디자인 변경 |
| `comment` | 주석 추가 및 변경 |
| `rename` | 파일 및 폴더 이름 변경 또는 이동 |
| `remove` | 파일 삭제 |
| `BREAKING CHANGE` | 호환성에 영향을 주는 주요 API 변경 |
| `HOTFIX` | 치명적인 버그의 긴급 수정 |

#### Commit Rules

- 커밋 유형을 제외한 제목과 본문은 한글로 작성한다.
- 제목은 영문 기준 50자 이내로 작성한다.
- 제목의 첫 글자가 영문인 경우 대문자로 작성한다.
- 제목 끝에 마침표를 붙이지 않는다.
- 제목 마지막에 관련 이슈 번호를 추가한다.
- 제목과 본문은 빈 줄로 구분한다.
- 본문에는 무엇을 변경했고 왜 변경했는지 작성한다.
- 여러 항목이 있는 경우 글머리 기호를 활용한다.
- 하나의 커밋에는 한 가지 변경 목적만 포함한다.

#### Commit Examples

```text
feat: 로그인 기능 구현 (#1)
fix: 동화 중복 생성 오류 수정 (#2)
refactor: 생성 상태 검증 로직 분리 (#3)
docs: AI 개발 지침 문서 작성 (#12)
test: 동화 생성 테스트 추가 (#5)
chore: Spring AI 의존성 추가 (#6)
```

### Issue & Pull Request Convention

Issue 및 PR 제목은 다음 형식을 따르며 타입은 대문자로 작성한다.

```text
[TYPE] 작업 내용
```

#### Examples

```text
[FEAT] 로그인 기능 구현
[FIX] 동화 중복 생성 오류 수정
[DOCS] AI 개발 지침 문서 작성
```

- Issue 작성 시 `.github/ISSUE_TEMPLATE/`의 기존 템플릿을 사용한다.
- PR 작성 시 `.github/pull_request_template.md`를 사용한다.
- 하나의 PR은 명확한 작업 목적과 범위를 갖도록 한다.
- 관련 이슈는 PR 본문에 `close #이슈번호` 형식으로 연결한다.
- 작업 내용과 변경 이유를 구체적으로 작성한다.
- 집중적으로 검토가 필요한 사항은 리뷰 요구사항에 명시한다.
- API, DB 및 공통 모듈 변경 시 영향 범위를 명시한다.
- 실제 수행한 테스트 및 검증 결과를 명시한다.
- Reviewers, Assignees, Labels 설정 여부를 확인한다.

### Code Review & Merge

- 리뷰어는 1명을 지정하며 돌아가면서 담당한다.
- 코드 리뷰는 요청 후 최대 2일 이내에 진행한다.
- CodeRabbit 리뷰를 확인하고 필요한 수정 사항을 반영한다.
- 필수 승인 수는 없으며 PR 작성자가 직접 Merge한다.
- Merge 완료 후 작업 브랜치를 즉시 삭제한다.
- 사용자의 명시적인 승인 없이 AI가 직접 Merge하거나 브랜치를 삭제하지 않는다.

## 10. Build & Verification

프로젝트에 포함된 Gradle Wrapper를 우선 사용한다.
명령어 실행 전 실제 프로젝트 설정과 사용 가능한 Task를 확인한다.

### Local Environment

- 로컬 애플리케이션 실행 전 Docker가 실행 중인지 확인한다.
- 기본 실행 프로필은 `local`이다.
- 로컬 실행 시 `compose.yaml`에 정의된 PostgreSQL이 자동으로 실행 및 연결된다.
- 테스트 실행 전 `docker compose up -d`를 통해 PostgreSQL을 실행한다.
- 테스트는 `application-test.yaml`의 설정을 사용한다.

### Gradle

| Purpose | macOS / Linux | Windows PowerShell |
| --- | --- | --- |
| Build | `./gradlew build` | `.\gradlew.bat build` |
| Run | `./gradlew bootRun` | `.\gradlew.bat bootRun` |
| Test | `./gradlew test` | `.\gradlew.bat test` |
| Check | `./gradlew check` | `.\gradlew.bat check` |
| Tasks | `./gradlew tasks` | `.\gradlew.bat tasks` |

### Docker Compose

```bash
# 컨테이너 상태 확인
docker compose ps

# 로컬 개발 환경 실행
docker compose up -d

# 로그 확인
docker compose logs

# 로컬 개발 환경 종료
docker compose down
```

- Docker Compose 실행 전 대상 환경 및 설정을 확인한다.
- 빌드 및 테스트 실패 시 원인을 분석하고 관련 변경사항을 검토한다.
- 기존 데이터 및 Docker Volume을 임의로 삭제하지 않는다.

## 11. AI Development Workflow

### Subagent 활용 원칙

- 사용자 요청과 실행 환경이 위임을 허용할 때만 기본 Subagent를 활용한다. 단순 변경과 PR 작성은 직접 처리한다.
- 독립적인 탐색·검토를 동시에 최대 2개까지 권장한다. 하위 작업자는 재위임하지 않고 읽기 전용으로 조사한다.
  파일 수정, Git 상태 변경, 외부 게시, 빌드·테스트 실행은 맡기지 않는다.
- 메인 Agent는 위임 전에 BE 전체 SHA와 관련 로컬 변경 범위를 확인한다. 정책 작업은 aepisode-context로
  기준 Workspace 전체 SHA를 먼저 정한다. 기준을 확인할 수 없으면 정책 판정을 보류한다.
- 자동 상속을 가정하지 않는다. 작업자에게 AGENTS.md와 관련 SKILL.md 경로, 담당 범위, 기준 SHA,
  명세 ID와 기대 결과를 전달한다. 원문 대조가 필요하면 동일 SHA로 필요한 명세만 조회한다.
- 메인 Agent가 근거와 기준 일치를 확인하고 중복을 제거한다. 의견이 갈리면 반례를 대조하고 미해결 사항을 남긴다.
  위임한 범위와 한계를 보고한다. 위임 불가·실패 시 직접 검토하고 독립 검증으로 표시하지 않는다.
- 같은 모델의 별도 작업은 독립 재검토로 구분한다. 서로 다른 모델 사용이 확인된 경우에만 모델 교차 검증으로 보고한다.

### Step 1. Analyze

- 사용자 요청과 작업 범위를 파악한다.
- 관련 Issue, 기능 명세, API 명세 및 서비스 정책을 확인한다.
- 서비스 정책에 영향을 주는 구현 계획, 개발, 테스트 및 리뷰에는 `aepisode-context` Skill을 사용한다.
  Node.js 22 이상에서 `node scripts/ai-context.mjs check`로 연결을 확인하고 필요한 명세만 조회한다.
  같은 작업과 교차 검증에는 동일한 Workspace 커밋 SHA를 사용한다. 초안과 미확정 정책은 구분한다.
  비공개 원문은 공개 산출물에 포함하지 않는다. 정책과 무관한 단순 수정은 조회를 생략한다.
- 기존 구현과 관련 코드를 먼저 탐색한다.
- 요구사항이 불명확하거나 상충하는 경우 사용자에게 확인한다.

### Step 2. Plan

규모가 크거나 영향 범위가 넓은 작업은 구현 전 다음 내용을 정리한다.

- 요구사항 및 기존 코드 분석
- 구현 전략 및 예상 변경 파일
- API 계약 및 데이터 모델 변경 여부
- 예외 처리 및 실패 시나리오
- 테스트 계획
- 추가 결정이 필요한 사항

아키텍처, API 계약, DB 스키마, 인증 및 인가에 영향을 미치는
중요한 변경은 구현 전 사용자와 합의한다.

### Step 3. Implement

- 합의된 요구사항과 구현 계획을 기준으로 작업한다.
- 기존 코드와 사용자의 작업을 보존한다.
- 변경 범위를 최소화하고 관련 테스트를 작성한다.
- 구현 과정에서 새로운 설계 결정이 필요한 경우 사용자에게 알린다.

### Implementation Scope

- 요청받은 기능과 직접적으로 관련된 코드만 수정한다.
- 요청과 무관한 기존 코드의 리팩토링 및 포맷 변경을 수행하지 않는다.
- 기존 코드의 문제점을 발견한 경우 작업 범위와 관련이 없다면 별도로 보고한다.
- 동일하거나 유사한 기능의 기존 구현체가 있는지 먼저 확인한다.
- 단순한 기능에 불필요한 인터페이스, 추상 클래스 및 디자인 패턴을 추가하지 않는다.
- 확정되지 않은 미래 요구사항을 예상하여 기능을 선제적으로 구현하지 않는다.
- 컴파일 및 테스트 오류를 해결하기 위해 기능을 제거하거나 임시로 우회하지 않는다.
- 하드코딩된 임시값 및 불필요한 디버깅 코드를 작업 완료 상태로 남기지 않는다.
- 다른 기능과의 의존성 등으로 후속 작업이 필요한 경우 TODO를 허용하며, 사유와 필요한 작업을 명확히 작성한다.
- 현재 작업 범위에 포함된 필수 구현을 TODO로 대체하지 않는다.

### Step 4. Verify

- 변경사항이 요구사항을 충족하는지 확인한다.
- 관련 테스트, 빌드 및 정적 분석을 수행한다.
- 예외 처리 및 누락된 시나리오를 검토한다.
- 다른 도메인 및 클라이언트에 미치는 영향을 확인한다.
- 필요한 경우 다른 AI 모델을 활용한 교차 검증을 수행한다.

### Step 5. Report

작업 완료 후 다음 내용을 간결하게 보고한다.

- 주요 변경사항 및 변경 파일
- 주요 설계 결정과 판단 근거
- 테스트 및 검증 결과
- 수행하지 못한 검증과 사유
- 추가 확인이 필요한 사항

사용자와의 의사소통 및 작업 결과 보고는 기본적으로 한국어로 작성한다.

## 12. Security & Restrictions

### Security

- API Key, Access Token, Password 등 인증 정보를 노출하지 않는다.
- Secret을 소스코드 및 Git 관리 대상 파일에 포함하지 않는다.
- 실제 사용자 및 아동의 개인정보를 개발용 AI 도구에 전달하지 않는다.
- 인증 정보, 육아 고민 및 동화 생성 원문을 로그에 기록하지 않는다.
- 테스트에 실제 사용자 개인정보 및 운영 데이터를 사용하지 않는다.
- Private Workspace의 비공개 문서를 Public Repository에 복사하지 않는다.

### Prohibited Actions

사용자의 명시적인 승인 없이 다음 작업을 수행하지 않는다.

- 신규 라이브러리 및 외부 서비스 도입
- 주요 기술 스택 및 아키텍처 변경
- 기존 API 계약 변경
- 요청 범위 외 대규모 리팩토링
- Git Commit, Push, Issue 및 PR 생성, Merge
- Force Push 및 Git History 변경
- 운영 DB 접근 및 데이터 변경
- AWS 리소스 생성, 수정 및 삭제
- Terraform Apply 및 Destroy
- 운영 환경 배포
- 복구가 어려운 파일 및 데이터 삭제

### AI Behavior

- 존재하지 않는 클래스, API, 설정 및 명세를 임의로 가정하지 않는다.
- 미확정 서비스 정책을 확정된 요구사항으로 취급하지 않는다.
- 테스트 통과를 목적으로 기존 테스트를 삭제하거나 검증을 완화하지 않는다.
- 확인하지 않은 내용을 사실로 설명하지 않는다.
- 실제 수행하지 않은 테스트를 성공으로 보고하지 않는다.
- 작업에 필요한 범위의 Context만 참조한다.

### Privacy & Authorization

- 아이 프로필, 육아 고민, 생성된 동화 및 피드백에 대한 접근 권한을 검증한다.
- 리소스 ID만으로 다른 사용자의 비공개 데이터에 접근할 수 없도록 한다.
- 요청 DTO로 전달받은 사용자 ID만을 신뢰하여 소유권을 판단하지 않는다.
- 인증된 사용자 정보를 기반으로 데이터 접근 권한을 검증한다.
- 비공개 동화와 공유된 동화의 접근 범위를 구분한다.
- 아동의 개인정보 및 원본 이미지, 음성 데이터를 불필요하게 저장하거나 외부에 전달하지 않는다.
- 비공개 리소스의 저장소 접근 권한을 임의로 공개 설정하지 않는다.
- 사용자 데이터의 보관 및 삭제 정책이 미확정인 경우 임의로 구현하지 않는다.

## 13. References

작업에 따라 다음 자료를 확인한다.

- 서비스 기획 및 기능 명세
- 서버 아키텍처 및 기술 의사결정 문서
- Git Convention 및 Code Convention
- API Specification 및 ERD
- 공통 응답 및 예외 처리 규칙
- 공통 AI 개발 지침 및 Skills

관련 자료에 접근할 수 없는 경우 확인하지 못한 내용을 명시한다.
현재 코드와 문서가 상충하는 경우 차이점과 영향 범위를 설명하고,
구현에 영향을 미치는 사항은 사용자에게 확인한다.
