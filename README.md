# 애피소드 서버

엄마의 육아 고민으로 아이가 주인공인 AI 동화를 만드는 서비스 **애피소드**의 백엔드 레포입니다.

## 기술 스택
Java 21 · Spring Boot 4.1 · Spring Data JPA · PostgreSQL 18 · Flyway · Spring AI · AWS (EC2, S3, SQS) · Docker · GitHub Actions · Terraform

## 로컬 실행
Docker 가 켜져 있으면 `local` 프로필에서 `compose.yaml` 의 PostgreSQL 이 자동으로 뜹니다.

```bash
./gradlew bootRun
```

테스트는 PostgreSQL 이 필요합니다.

```bash
docker compose up -d
./gradlew test
```

## 브랜치 전략
Git Flow. `main`(배포) ← `develop`(개발) ← `타입/#이슈번호` (예: `feat/#1`)

## 커밋 컨벤션
`타입: 한글 제목 (#이슈번호)` 예) `feat: 로그인 기능 구현 (#1)`
