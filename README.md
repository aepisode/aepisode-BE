# 🐰 Aepisode Server

엄마의 육아 고민으로 아이가 주인공인 AI 동화를 만드는 서비스 **애피소드**의 백엔드 레포입니다.



## 🛠️ 기술 스택

| 분류 | 기술 |
| --- | --- |
| 언어 | Java 21 |
| 프레임워크 | Spring Boot 4.1.0 |
| ORM | Spring Data JPA |
| DB | PostgreSQL 18 |
| DB 마이그레이션 | Flyway |
| AI 연동 | Spring AI 2.0.4 |
| 비동기 처리 | AWS SQS |
| 스토리지 | AWS S3 |
| 인프라 | AWS EC2, Terraform |
| 컨테이너 | Docker, Docker Compose |
| CI/CD | GitHub Actions |
| 협업 | GitHub, Notion |



## 🏗️ 아키텍처

**Modular Monolith + Async Worker**

- API 서버는 동화 생성 요청을 접수하고 작업 ID를 반환합니다.
- 실제 AI 생성(동화·이미지·음성)은 SQS를 거쳐 Worker가 비동기로 처리합니다.
- 외부 AI 연동은 `StoryGenerator`, `ImageGenerator`, `VoiceGenerator` 인터페이스로 분리해 모델 교체에 대응합니다.



## 📂 패키지 구조

도메인별로 패키지를 구성하고, 각 도메인 내부를 역할에 따라 구분합니다.

아래는 개발 시 사용할 예정 구조입니다. 빈 패키지는 Git에 포함되지 않으므로 실제 코드 작성 시 생성합니다.

```text
org.sopt.aepisode
├── AepisodeApplication.java
├── global
│   ├── config
│   ├── entity
│   ├── response
│   └── exception
└── {도메인}
    ├── controller
    ├── service
    ├── repository
    ├── domain
    └── dto
```

| 폴더명 | 설명 |
| --- | --- |
| `global` | 여러 도메인에서 사용하는 공통 코드 |
| `global/config` | JPA Auditing 등 공통 설정 |
| `global/entity` | 공통 엔티티 `BaseTimeEntity` (생성·수정 시각) |
| `global/response` | 공통 응답 객체 `BaseResponse` |
| `global/exception` | 에러 코드, 공통 예외, `GlobalExceptionHandler` |
| `main/resources/db/migration` | Flyway 마이그레이션 SQL |
| `test` | 테스트 코드 |



## 🌿 브랜치 전략

Git Flow를 사용합니다. 작업 브랜치는 `develop`에서 생성하고, PR을 통해 `develop`에 병합합니다. 릴리즈 시점에 `develop`을 `main`에 병합해 배포합니다.

| 브랜치 | 용도 |
| --- | --- |
| `main` | 배포 |
| `develop` | 개발 통합 |
| `타입/#이슈번호` | 개별 작업 |

- 브랜치 예시: `feat/#1`, `fix/#2`, `chore/#3`
- 작업 시작 전 관련 이슈를 생성합니다.
- 최신 `develop`을 기준으로 작업 브랜치를 생성합니다.



## 📝 커밋/이슈/PR 컨벤션

커밋 메시지는 `타입: 작업 내용 (#이슈번호)` 형식으로 작성합니다.

| 타입 | 설명 | 예시 |
| --- | --- | --- |
| ✨ `feat` | 새로운 기능 추가 | `feat: 로그인 기능 구현 (#1)` |
| 🐛 `fix` | 버그 수정 | `fix: 동화 중복 생성 오류 수정 (#2)` |
| ♻️ `refactor` | 코드 리팩토링 | `refactor: 생성 상태 검증 로직 분리 (#3)` |
| 📝 `docs` | 문서 수정 | `docs: README 수정 (#4)` |
| ✅ `test` | 테스트 코드 추가/수정 | `test: 동화 생성 테스트 추가 (#5)` |
| 🔨 `chore` | 의존성, 설정 등 기타 수정 | `chore: Spring AI 의존성 추가 (#6)` |

- 그 외 타입(`style`, `comment`, `rename`, `remove`, `HOTFIX` 등)은 노션 컨벤션을 참고합니다.
- 제목은 50자 이내, 끝에 `.`을 붙이지 않습니다.
- 한 커밋에는 한 가지 변경만 담습니다.

이슈와 PR 제목은 `[타입] 작업 내용` 형식으로 작성합니다. 타입은 대문자로 씁니다.

- 예시: `[FEAT] 로그인 기능 구현`, `[FIX] 동화 중복 생성 오류 수정`, `[DOCS] README 작성`



## 🤝 코드 리뷰 및 머지 규칙

- 리뷰어는 1명을 지정하며, 돌아가면서 맡습니다.
- 리뷰는 요청 후 최대 2일 이내에 진행합니다.
- CodeRabbit 리뷰를 받고 수정한 뒤 머지합니다.
- 필수 승인 수는 없으며, PR 작성자가 직접 머지합니다.
- 머지 후 작업 브랜치는 바로 삭제합니다.



## ⚙️ 초기 설정 안내

- 로컬 실행 시 Docker가 켜져 있어야 합니다. `compose.yaml`의 PostgreSQL이 자동으로 실행·연결됩니다.
- 로컬 실행 전 JWT 서명에 사용할 `JWT_SECRET` 환경 변수를 설정합니다. `openssl rand -base64 32` 명령어로 생성할 수 있습니다. 테스트는 테스트 전용 JWT 설정을 사용합니다.
- 대본 AI를 실제로 부르려면 `OPENAI_API_KEY` 환경 변수를 설정합니다. 없어도 서버는 켜지지만 대본을 만들 수 없습니다. 테스트는 가짜 AI를 써서 키가 필요 없습니다.
- Google 로그인에 사용할 웹 애플리케이션 유형의 클라이언트 ID를 `GOOGLE_CLIENT_IDS` 환경 변수로 설정합니다. 여러 개면 쉼표로 구분합니다.
- 테스트 실행 전 `docker compose up -d`로 PostgreSQL을 띄웁니다.
- DB 스키마 변경은 `src/main/resources/db/migration`에 Flyway SQL(`V1__설명.sql`)로 추가합니다.
- 비밀번호, API 키 등 민감한 정보는 저장소에 커밋하지 않습니다.

### Apple 로그인 로컬 연동

Apple 로그인을 실제로 연동할 때는 프로젝트 루트의 `.env`에 환경 변수를 추가합니다. 기존 파일이 있다면 그대로 사용합니다.

```bash
touch .env
chmod 600 .env
nano .env
```

```dotenv
APPLE_CLIENT_ID='<앱의 Bundle ID>'
APPLE_TEAM_ID='<Apple Team ID>'
APPLE_KEY_ID='<Apple Key ID>'
APPLE_PRIVATE_KEY='-----BEGIN PRIVATE KEY-----\n<개인 키 본문>\n-----END PRIVATE KEY-----'
APPLE_REFRESH_TOKEN_ENCRYPTION_KEY='<로컬 전용 Base64 암호화 키>'
APPLE_LOGIN_ENABLED=true
```

기존 `JWT_SECRET` 설정을 유지한 상태에서 실행합니다.

```bash
(set -a; source ./.env; set +a; ./gradlew bootRun)
```

- `APPLE_PRIVATE_KEY`에는 `.p8` 파일의 PEM 내용에서 줄바꿈을 `\n`으로 바꾼 한 줄의 값을 설정합니다. Docker Compose도 `.env`를 읽으므로 파일 경로나 `$(cat ...)` 같은 셸 명령을 값으로 사용하지 않습니다.
- Refresh Token 암호화 키는 `openssl rand -base64 32`로 한 번 생성해 안전하게 보관하고 같은 로컬 DB를 사용하는 동안 유지합니다. JWT 서명 키와 공유하지 않습니다.
- 일반 테스트에는 실제 Apple 인증 정보가 필요하지 않습니다. Apple 로그인을 활성화하지 않은 터미널에서 실행합니다.
- 개발·운영 서버 설정은 [배포 가이드](deploy/README.md#환경-변수-추가)를 참고합니다.
