# 🚀 Deploy (EC2 + Docker Compose)

배포 서버(EC2) **한 대**에서 Docker Compose로 앱을 실행합니다. 서버에는 이 `deploy/` 폴더만 있으면 됩니다.

## 📦 구성

| 컨테이너 | 역할 | 메모리 제한 |
| --- | --- | --- |
| `nginx` | 외부 요청을 받아 전달 (`/` → prod, `/dev/` → dev), 80 포트만 공개 | 64MB |
| `app-prod-blue` / `app-prod-green` | 운영 앱 컨테이너 자리 2개. 평소엔 하나만 켜져 있고, 배포할 때 잠깐 둘 다 켜졌다가 새 버전만 남음 (무중단 배포) | 각 400MB |
| `app-dev` | 개발 서버 | 350MB |

- 앱 이미지: `ghcr.io/aepisode/aepisode-be:<태그>`
- DB: RDS PostgreSQL (`aepisode_prod`, `aepisode_dev`), SSL 연결
- actuator(`/actuator/**`)는 외부에 공개하지 않습니다. 헬스 체크는 nginx 컨테이너 안에서만 합니다.
- 로그는 컨테이너당 10MB × 3개까지만 보관합니다.

## 🔒 서버에만 두는 파일 (절대 커밋 금지)

| 파일 | 만드는 법 |
| --- | --- |
| `env/prod.env` | `env/prod.env.example`을 복사해 실제 값 입력 |
| `env/dev.env` | `env/dev.env.example`을 복사해 실제 값 입력 |
| `nginx/conf.d/upstream/prod.inc` | `deploy.sh`가 자동 생성 (현재 prod 색) |

## 🔁 배포

```bash
cd deploy
./deploy.sh prod <이미지 태그>   # 운영: blue/green 무중단 배포
./deploy.sh dev  <이미지 태그>   # 개발: 재시작 배포 (잠깐 끊김)
```

운영(prod) 배포 순서
0. 메모리 확보를 위해 dev가 켜져 있으면 잠시 중지 (배포가 끝나면 성공·실패와 관계없이 다시 시작)
1. 쉬고 있는 색(예: green)에 새 버전을 띄움
2. 새 컨테이너 헬스 체크 (최대 200초)
3. nginx 설정을 새 색으로 바꾸고 reload
4. nginx를 거쳐서도 정상인지 다시 확인
5. 이전 색(blue) 종료. 이전 이미지는 남겨 두어 바로 되돌릴 수 있음

중간에 실패하면 새 컨테이너를 내리고 **기존 버전을 그대로 유지**합니다.

개발(dev) 배포 순서
1. 지금 쓰는 이미지를 기억해 둠
2. dev 컨테이너를 새 버전으로 교체 (컨테이너가 하나라 잠깐 끊김)
3. 헬스 체크 실패 시 기억해 둔 이전 이미지로 다시 띄우고, 배포는 실패로 처리
   - 첫 배포라 이전 이미지가 없으면 dev를 중지하고 실패로 끝냄

배포할 때마다(dev, prod 모두) nginx 설정을 먼저 검사한 뒤 적용(reload)합니다. 설정에 오류가 있으면 이전 설정으로 되돌리고, 앱은 건드리지 않고 배포를 실패로 끝냅니다.

동시에 두 배포가 시작되면 서버에서 잠금(flock)으로 순서대로 처리합니다. 앞 배포가 10분 넘게 끝나지 않으면 뒤 배포는 아무것도 바꾸지 않고 실패합니다.

## 🔙 되돌리기

이전 태그로 다시 배포하면 됩니다.

```bash
./deploy.sh prod <이전 태그>
```

- 이미 적용된 DB 마이그레이션(Flyway)은 되돌려지지 않습니다. 이전 버전 앱이 새 스키마에서도 동작하는지 확인하고 되돌리세요.
- GitHub Actions에서 예전 실행을 Re-run하면 최신 커밋이 아니라서 배포를 건너뜁니다. 되돌릴 때는 위 명령을 쓰거나, revert 커밋을 머지하세요.

## 🧪 로컬에서 테스트

```bash
docker build -t aepisode-be:local .
cd deploy
# env/prod.env, env/dev.env를 로컬 DB 값으로 만든 뒤
IMAGE=aepisode-be PULL=0 ./deploy.sh prod local
```

## 🤖 자동 배포 (GitHub Actions, `.github/workflows/cd.yml`)

| 브랜치 push | 동작 |
| --- | --- |
| `develop` | 테스트 → amd64 이미지 빌드 → GHCR 푸시 → dev 배포 |
| `main` | 테스트 → amd64 이미지 빌드 → GHCR 푸시 → production 환경 승인 → prod 배포 |

- 이미지 태그는 커밋 SHA(앞 12자리)라 덮어쓰지 않습니다. 되돌릴 때는 이전 커밋의 태그로 `./deploy.sh prod <태그>`.
- PR에서는 실행되지 않습니다(시크릿 노출 방지).
- 테스트와 이미지 빌드는 동시에 돌 수 있고, 배포 job만 dev·prod 각각 줄을 섭니다. 대기 중인 배포는 같은 브랜치의 더 새 배포로만 대체되고, dev와 prod가 서버에서 겹치는 건 `deploy.sh`의 잠금으로 막습니다.
- 배포 직전에 브랜치의 최신 커밋인지 확인합니다. 빌드가 늦게 끝난 이전 커밋은 배포하지 않습니다.
- 배포가 실패하면 워크플로도 실패로 표시됩니다. prod는 기존 버전을 유지하고, dev는 이전 이미지로 되돌립니다.

### GitHub Secrets (Settings → Secrets and variables → Actions)

| 이름 | 내용 |
| --- | --- |
| `DEPLOY_HOST` | 서버 공인 IP |
| `DEPLOY_SSH_KEY` | 배포 전용 SSH 개인키 (팀원에게 나눠 준 pem과 다른 키) |
| `DEPLOY_KNOWN_HOSTS` | 서버 호스트 키 (`ssh-keyscan -t ed25519 <서버 IP>` 결과) |

- GHCR 푸시는 GitHub가 자동으로 주는 `GITHUB_TOKEN`을 쓰므로 따로 만들 필요가 없습니다.

### 서버 최초 준비 (1회)

1. 배포 전용 키를 만들고 공개키를 서버에 등록합니다.
   ```bash
   # 로컬에서
   ssh-keygen -t ed25519 -f ~/.ssh/aepisode-deploy -C "github-actions-deploy" -N ""
   # 서버에서: ~/.ssh/authorized_keys 에 'restrict <공개키 내용>' 한 줄 추가 (포워딩, 터미널 할당 차단. 명령 실행 권한은 팀원 pem과 같으니 유출에 주의)
   ```
   개인키(`~/.ssh/aepisode-deploy`) 내용은 `DEPLOY_SSH_KEY` 시크릿에만 넣고, 로컬 파일은 지웁니다.
2. 앱 전용 DB 사용자를 만듭니다. (RDS 마스터 계정은 앱에서 쓰지 않습니다)
   - 마스터 비밀번호는 Secrets Manager가 7일마다 자동으로 바꿉니다. 앱이 마스터 계정을 쓰면 비밀번호가 바뀌는 순간 접속이 끊깁니다.
   - 그래서 DB마다 전용 사용자를 하나씩 만들고, 자기 DB에만 권한을 줍니다. (Flyway 마이그레이션을 위해 자기 DB의 테이블 생성·변경 권한 포함)
   ```sql
   -- 마스터 계정으로 aepisode_prod 에 접속해서 실행
   CREATE ROLE aepisode_prod_app LOGIN PASSWORD '<강한 비밀번호>';
   REVOKE ALL ON DATABASE aepisode_prod FROM PUBLIC;
   GRANT CONNECT, TEMPORARY ON DATABASE aepisode_prod TO aepisode_prod_app;
   GRANT USAGE, CREATE ON SCHEMA public TO aepisode_prod_app;

   -- 마스터 계정으로 aepisode_dev 에 접속해서 실행
   CREATE ROLE aepisode_dev_app LOGIN PASSWORD '<다른 강한 비밀번호>';
   REVOKE ALL ON DATABASE aepisode_dev FROM PUBLIC;
   GRANT CONNECT, TEMPORARY ON DATABASE aepisode_dev TO aepisode_dev_app;
   GRANT USAGE, CREATE ON SCHEMA public TO aepisode_dev_app;
   ```
   - prod 사용자는 dev DB에, dev 사용자는 prod DB에 접속할 수 없습니다.
   - 이 비밀번호는 `env/*.env`에만 넣고 다른 곳에 적지 않습니다.
3. 서버에 환경 변수 파일을 만듭니다. (`DB_USERNAME`, `DB_PASSWORD`는 2번에서 만든 앱 전용 사용자)
   ```bash
   mkdir -p ~/aepisode/deploy/env
   # prod.env.example, dev.env.example 형식으로 값 입력
   vi ~/aepisode/deploy/env/prod.env
   vi ~/aepisode/deploy/env/dev.env
   chmod 600 ~/aepisode/deploy/env/*.env
   ```
4. GHCR 패키지를 Public으로 바꿉니다. 새 패키지는 처음에 Private로 만들어져서, 그대로 두면 서버가 이미지를 받지 못해 첫 배포가 실패합니다(기존 버전에는 영향 없음).
   - 순서: CD 워크플로가 처음 실행되어 이미지를 푸시 → GitHub → Packages → `aepisode-be` → Package settings → Change visibility → Public → 실패한 배포 job을 Re-run
   - Public이면 서버에 GHCR 로그인 정보(토큰)를 둘 필요가 없습니다. 레포가 공개라 이미지 공개도 문제없고, 이미지에는 비밀 값이 들어가지 않습니다.

### 환경 변수 추가

1. 공유받은 pem으로 서버에 접속합니다. (`ssh -i aepisode-ec2.pem ubuntu@<서버 IP>`)
2. `~/aepisode/deploy/env/`의 `dev.env`, `prod.env`에 값을 추가합니다.
3. 그다음 PR을 머지합니다. 배포될 때 새 값이 적용됩니다.

- `env/*.env.example`에는 변수 이름만 추가하고, 실제 값은 레포에 올리지 않습니다.
- 값이 없으면 앱이 켜지지 않아 배포가 실패합니다. (기존 버전은 유지)
