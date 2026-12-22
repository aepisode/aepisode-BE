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
- 패키지 구조가 미확정인 경우 임의로 새로운 구조를 정의하지 않는다.

### Async Worker

- API 요청 처리와 실제 생성 작업의 책임을 분리한다.
- 비동기 작업의 처리 상태와 데이터 정합성을 유지한다.
- SQS 메시지의 중복 전달을 고려하여 멱등성을 확보한다.
- 실패, 재시도, Timeout 및 DLQ 처리 시나리오를 고려한다.
- DB 상태 변경과 메시지 발행 사이의 실패 가능성을 검토한다.
- 재시도 정책 및 작업 상태 전이는 확정된 서비스 정책을 따른다.

## 4. Code Convention

### Naming Convention

| Target | Convention | Example |
| --- | --- | --- |
| Class | PascalCase | UserRepository |
| Method | camelCase | getUserInfo() |
| Variable | camelCase | userName |
| Constant | UPPER_SNAKE_CASE | MAX_RETRY_COUNT |
| Package | lowercase | com.team.app |

### General Rules

- 기존 프로젝트의 코드 스타일과 포맷을 유지한다.
- 클래스, 메서드, 변수의 이름은 역할과 의도를 명확하게 표현한다.
- 클래스와 메서드는 명확한 책임을 갖도록 작성한다.
- 불필요한 축약어, 매직 넘버, 중복 코드 및 불필요한 주석을 지양한다.
- 주석이 필요한 경우 구현 의도와 설계 이유를 중심으로 작성한다.
- 설정 파일 및 리소스는 기존 디렉터리 구조와 네이밍 규칙을 따른다.
- 환경에 따라 변경되는 값은 외부 설정을 활용한다.

## 5. API & Exception Handling

### API

- 구현 전 관련 API 명세 및 기존 구현을 확인한다.
- 프로젝트에서 정의한 공통 응답 형식을 사용한다.
- 요청 및 응답 DTO와 Entity의 책임을 분리한다.
- Entity를 외부 API 응답에 직접 노출하지 않는다.
- 입력값의 유효성과 사용자 접근 권한을 검증한다.
- API 계약 변경 시 기존 클라이언트와의 호환성을 검토한다.

### Exception Handling

- 프로젝트에서 정의한 공통 예외 처리 구조를 따른다.
- 기존 예외 클래스와 에러 코드를 우선 활용한다.
- 동일한 의미의 예외 및 에러 코드를 중복 생성하지 않는다.
- 외부 API 오류와 내부 비즈니스 오류를 구분한다.
- 예외를 무시하거나 내부 구현 정보 및 민감정보를 응답에 노출하지 않는다.
- 공통 처리 규칙이 미확정인 경우 독자적인 구조를 추가하지 않는다.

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
- 잘못된 입력값 및 경계 조건
- 존재하지 않는 데이터
- 접근 권한이 없는 데이터
- 중복 요청 및 동시성 문제
- 외부 API 실패
- 비동기 작업 실패 및 재처리
- 기존 기능에 대한 회귀 오류

## 9. Git Convention

- 프로젝트에서 정의한 브랜치 전략과 네이밍 규칙을 준수한다.
- 기존 커밋 메시지 컨벤션을 따른다.
- Issue 및 PR 작성 시 `.github/`의 기존 템플릿을 사용한다.
- Issue 및 PR 제목은 프로젝트의 `[TYPE] 제목` 형식을 따른다.
- 하나의 PR은 명확한 작업 목적과 범위를 갖도록 한다.
- API, DB 및 공통 모듈 변경 시 영향 범위를 명시한다.
- PR에는 관련 Issue, 작업 내용, 리뷰 요구사항 및 실제 검증 결과를 작성한다.
- 프로젝트의 코드 리뷰 및 Merge 규칙을 준수한다.

## 10. Build & Verification

프로젝트에 포함된 Gradle Wrapper를 우선 사용한다.
명령어 실행 전 실제 프로젝트 설정과 사용 가능한 Task를 확인한다.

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

### Step 1. Analyze

- 사용자 요청과 작업 범위를 파악한다.
- 관련 Issue, 기능 명세, API 명세 및 서비스 정책을 확인한다.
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
- Git Commit, Push, PR 생성 및 Merge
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