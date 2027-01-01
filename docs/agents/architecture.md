# 아키텍처와 코드 컨벤션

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
    ├── infrastructure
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
| `infrastructure` | 외부 서비스 연동. 서비스별 하위 패키지로 나눈다 (예: `infrastructure/google`) |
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

### Dependency Rules

- Controller에서 Repository에 직접 접근하지 않는다.
- Repository에서 Service 및 Controller를 참조하지 않는다.
- Domain 계층에서 Controller 및 API 요청·응답 DTO를 참조하지 않는다.
- 다른 도메인의 데이터가 필요한 경우 해당 도메인이 공개한 Service 또는 인터페이스를 통해 접근한다.
- 도메인 간 순환 참조를 허용하지 않는다.
- 순환 참조 해결을 목적으로 @Lazy 등을 임의로 적용하지 않는다.
- 특정 도메인에 종속된 로직을 편의상 global 영역으로 이동하지 않는다.
- 아키텍처 테스트가 존재하는 경우 해당 테스트를 준수한다.

## Code Convention

### Naming Convention

| Target | Convention | Example |
| --- | --- | --- |
| Class | PascalCase | UserRepository |
| Method (테스트 메서드 제외) | camelCase | getUserInfo() |
| Variable | camelCase | userName |
| Constant | UPPER_SNAKE_CASE | MAX_RETRY_COUNT |
| Package | lowercase | org.sopt.aepisode |

### General Rules

- 기존 프로젝트의 코드 스타일과 포맷을 유지한다.
- 클래스, 메서드, 변수의 이름은 역할과 의도를 명확하게 표현한다.
- 클래스와 메서드는 명확한 책임을 갖도록 작성한다.
- 불필요한 축약어, 매직 넘버, 중복 코드를 지양한다.
- 코드만 읽어도 알 수 있는 동작은 주석으로 반복하지 않는다.
- 비즈니스 규칙, 트랜잭션, 재시도, 동시성 처리처럼 구현 이유나 실행 순서가 중요한 부분은 해당 방식을 선택한 이유와 순서를 바꾸면 생기는 문제를 주석으로 자세히 설명한다.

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
