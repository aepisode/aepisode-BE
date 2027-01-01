# 🚀 Deploy (EC2 + Docker Compose)

배포 서버(EC2) **한 대**에서 Docker Compose로 앱을 실행합니다. 서버에는 이 `deploy/` 폴더만 있으면 됩니다.

## 📦 구성

| 컨테이너 | 역할 | 메모리 제한 |
| --- | --- | --- |
| `nginx` | 외부 요청을 주소별로 전달 (아래 표), 80·443 포트만 공개 | 64MB |
| `app-prod-blue` / `app-prod-green` | 운영 앱 컨테이너 자리 2개. 평소엔 하나만 켜져 있고, 배포할 때 잠깐 둘 다 켜졌다가 새 버전만 남음 (무중단 배포) | 각 400MB |
| `app-dev` | 개발 서버 | 350MB |

| 주소 | 연결 |
| --- | --- |
| `api.aepisod.com` | 운영(prod) |
| `dev-api.aepisod.com` | 개발(dev), 접두어 없이 |
| 서버 IP | `/` → 운영, `/dev/` → 개발. 앱이 도메인으로 옮길 때까지 유지 |
| 그 밖의 주소 | 응답 없이 연결 끊음 |

- 앱 이미지: AWS ECR 비공개 저장소 `aepisode-be` (태그 `dev-<커밋 12자리>`, `prod-<커밋 12자리>`)
  - 서버는 EC2에 붙은 역할(`aepisode-app-server`, 이 저장소 읽기만)로 받습니다. 서버에 AWS 키나 비밀번호를 두지 않습니다.
  - ECR 주소(계정 번호 포함)는 레포에 적지 않습니다. GitHub Secret `ECR_REGISTRY`와 서버의 `deploy/.image`에만 있습니다.
- DB: RDS PostgreSQL (`aepisode_prod`, `aepisode_dev`), SSL 연결
- actuator(`/actuator/**`)는 외부에 공개하지 않습니다. 헬스 체크는 nginx 컨테이너 안에서만 합니다.
- 스웨거는 dev에서만 켭니다: `https://dev-api.aepisod.com/swagger-ui/index.html` (서버 IP로는 `/dev/swagger-ui/index.html`). 운영(prod)에서는 꺼져 있습니다.
- HTTPS는 서버에 인증서가 있을 때만 켜집니다. 아래 [HTTPS](#-https) 참고
- 로그는 컨테이너당 10MB × 3개까지만 보관합니다.

## 🔒 서버에만 두는 파일 (절대 커밋 금지)

| 파일 | 만드는 법 |
| --- | --- |
| `env/prod.env` | `env/prod.env.example`을 복사해 실제 값 입력 |
| `env/dev.env` | `env/dev.env.example`을 복사해 실제 값 입력 |
| `nginx/conf.d/upstream/prod.inc` | `deploy.sh`가 자동 생성 (현재 prod 색) |
| `nginx/conf.d/https/https.conf` | `deploy.sh`·`https.sh`가 IP 인증서가 있을 때만 `nginx/https.conf`를 복사 |
| `nginx/conf.d/https-domain/*` | `deploy.sh`·`https.sh`가 도메인 인증서가 있을 때만 `nginx/https-domain.conf`, `nginx/https-domain-redirect.inc`를 복사 |
| `/etc/letsencrypt` (서버 폴더) | certbot이 만드는 인증서. 레포에 절대 넣지 않음 |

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

배포할 때마다(dev, prod 모두) nginx 설정을 먼저 검사한 뒤 적용(reload)합니다. 이때 인증서가 있으면 HTTPS를 켜고, 없거나 쓸 수 없으면 HTTP만 켭니다 (인증서 문제로 배포가 막히지 않음). nginx 컨테이너는 compose 정의(포트·폴더 연결)가 바뀌었을 때만 다시 만들어지고, 이때 몇 초 끊깁니다. 설정에 오류가 있으면 이전 설정으로 되돌리고, 앱은 건드리지 않고 배포를 실패로 끝냅니다.

동시에 두 배포가 시작되면 서버에서 잠금(flock)으로 순서대로 처리합니다. 앞 배포가 10분 넘게 끝나지 않으면 뒤 배포는 아무것도 바꾸지 않고 실패합니다.

## 🔙 되돌리기

이전 태그로 다시 배포하면 됩니다. 서버가 ECR에서 직접 받으므로 ECR에 남아 있는 버전(dev·prod 각각 최근 10개)이면 어느 것이든 됩니다.

```bash
cd ~/aepisode/deploy
./deploy.sh prod prod-<이전 커밋 12자리>
./deploy.sh dev  dev-<이전 커밋 12자리>
```

- 태그 목록: AWS 콘솔 → ECR → `aepisode-be`, 또는 서버에 남은 이미지 `docker images | grep aepisode-be`
- prod에는 `prod-` 태그만, dev에는 `dev-` 태그만 쓸 수 있습니다.

- 이미 적용된 DB 마이그레이션(Flyway)은 되돌려지지 않습니다. 이전 버전 앱이 새 스키마에서도 동작하는지 확인하고 되돌리세요.
- GitHub Actions에서 예전 실행을 Re-run하면 최신 커밋이 아니라서 배포를 건너뜁니다. 되돌릴 때는 위 명령을 쓰거나, revert 커밋을 머지하세요.

## 🧪 로컬에서 테스트

```bash
docker build -t aepisode-be:local .
cd deploy
# env/prod.env, env/dev.env를 로컬 DB 값으로 만든 뒤
# 인증서 폴더는 로컬 폴더로 바꿔서 실행 (기본값 /etc/letsencrypt는 맥에서 연결할 수 없음)
mkdir -p /tmp/aepisode-le /tmp/aepisode-acme
LETSENCRYPT_DIR=/tmp/aepisode-le ACME_WEBROOT=/tmp/aepisode-acme IMAGE=aepisode-be PULL=0 ./deploy.sh prod prod-local
```

## 🤖 자동 배포 (GitHub Actions, `.github/workflows/cd.yml`)

| 브랜치 push | 동작 |
| --- | --- |
| `develop` | 테스트 → amd64 이미지 빌드 → ECR 푸시(`dev-` 태그) → dev 배포 |
| `main` | 테스트 → amd64 이미지 빌드 → ECR 푸시(`prod-` 태그) → production 환경 승인 → prod 배포 |

- 이미지 태그는 `dev-`/`prod-` + 커밋 SHA 앞 12자리이고, ECR이 같은 태그를 덮어쓰지 못하게 막습니다. 같은 커밋을 다시 실행하면 이미 올라간 이미지를 그대로 씁니다.
- ECR에는 dev·prod 이미지를 각각 최근 10개만 남기고 자동으로 지웁니다(저장 요금 절감). 서버에는 각각 최근 3개와 실행 중인 이미지가 남습니다.
- GitHub Actions는 OIDC로 배포할 때만 15분짜리 AWS 권한을 받아 ECR에 올립니다. 이 권한은 이 레포의 `develop`·`main` push에서만 받을 수 있습니다(PR, 다른 브랜치, 포크 불가).
- PR에서는 실행되지 않습니다(시크릿 노출 방지).
- 테스트와 이미지 빌드는 동시에 돌 수 있고, 배포 job만 dev·prod 각각 줄을 섭니다. 대기 중인 배포는 같은 브랜치의 더 새 배포로만 대체되고, dev와 prod가 서버에서 겹치는 건 `deploy.sh`의 잠금으로 막습니다.
- 배포 직전에 브랜치의 최신 커밋인지 확인합니다. 빌드가 늦게 끝난 이전 커밋은 배포하지 않습니다.
- 배포가 실패하면 워크플로도 실패로 표시됩니다. prod는 기존 버전을 유지하고, dev는 이전 이미지로 되돌립니다.

### GitHub Secrets

레포 시크릿 (Settings → Secrets and variables → Actions)

| 이름 | 내용 |
| --- | --- |
| `DEPLOY_HOST` | 서버 공인 IP |
| `DEPLOY_KNOWN_HOSTS` | 서버 호스트 키 (`ssh-keyscan -t ed25519 <서버 IP>` 결과) |
| `AWS_ROLE_ARN` | ECR에 올릴 때 쓰는 역할 (`terraform output github_actions_role_arn`) |
| `ECR_REGISTRY` | ECR 레지스트리 주소 (`terraform output ecr_registry`) |

환경 시크릿 (Settings → Environments → 환경 선택 → Environment secrets)

| 환경 | 사용 브랜치 | 이름 | 내용 |
| --- | --- | --- | --- |
| `development` | `develop` | `DEPLOY_SSH_KEY` | dev 배포 전용 SSH 개인키 |
| `production` | `main` (승인 필요) | `DEPLOY_SSH_KEY` | prod 배포 전용 SSH 개인키 |

- 배포 키는 dev와 prod를 나눠서, dev 배포 job은 prod 키를 꺼낼 수 없습니다. 두 키 모두 팀원에게 나눠 준 pem과 다른 키입니다.
- 같은 이름의 레포 시크릿이 있으면 환경 시크릿이 없을 때 레포 시크릿이 대신 쓰입니다. 그래서 `DEPLOY_SSH_KEY`는 레포 시크릿으로 두지 않습니다.
- AWS 키(액세스 키)는 어디에도 등록하지 않습니다. `AWS_ROLE_ARN`, `ECR_REGISTRY`는 비밀번호는 아니지만 계정 번호가 들어 있어 로그에 가려지도록 시크릿으로 둡니다.

### 서버 최초 준비 (1회)

1. dev, prod 배포 전용 키를 하나씩 만들고 공개키를 서버에 등록합니다.
   ```bash
   # 로컬에서
   ssh-keygen -t ed25519 -f ~/.ssh/aepisode-deploy-dev -C "github-actions-deploy-dev" -N ""
   ssh-keygen -t ed25519 -f ~/.ssh/aepisode-deploy-prod -C "github-actions-deploy-prod" -N ""
   # 서버에서: ~/.ssh/authorized_keys 에 키마다 'restrict <공개키 내용>' 한 줄씩 추가 (포워딩, 터미널 할당 차단. 명령 실행 권한은 팀원 pem과 같으니 유출에 주의)
   ```
   각 개인키 내용은 해당 환경의 `DEPLOY_SSH_KEY` 시크릿에만 넣고, 로컬 파일은 안전한 곳에 따로 보관하거나 지웁니다.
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
4. 서버에 ECR 로그인 도우미를 설치합니다. (새로 만드는 서버는 `user_data.sh`가 설치)
   ```bash
   sudo apt-get install -y amazon-ecr-credential-helper
   ```
   - 도우미는 EC2 역할로 그때그때 ECR 로그인 토큰을 받아 씁니다. `deploy.sh`가 이 폴더 전용 docker 설정(`deploy/.docker/config.json`)에 "ECR은 도우미 사용"만 적고, 토큰 캐시도 꺼서 서버에 로그인 정보가 남지 않습니다.
   - 개발·운영 앱은 IMDSv2에서 같은 EC2 역할의 임시 인증 정보를 받습니다. 브리지를 분리해도 이 역할에 부여된 AWS 권한은 공유합니다.
   - Docker 브리지를 거쳐 응답을 받을 수 있도록 홉 제한을 2로 설정합니다. 먼저 아래 절차에 따라 호스트 방화벽을 설치하고 전용 브리지에 앱만 연결되는지 확인합니다.

### EC2 메타데이터 접근 제한 설치

새 EC2를 준비하거나 방화벽 스크립트·systemd 설정을 변경했을 때 진행합니다. 두 파일은 자동 배포 대상에서 제외되어 있으므로, 배포할 커밋에 포함된 버전을 서버에 직접 설치합니다.

1. 로컬 저장소 루트에서 두 파일을 EC2로 전송합니다. `<키 파일 경로>`와 `<서버 IP>`는 접속 환경에 맞게 바꿉니다.

   ```bash
   scp -i "<키 파일 경로>" deploy/configure-imds-access.sh deploy/systemd/docker.service.d/10-imds-access.conf ubuntu@<서버 IP>:~/
   ```

2. EC2에 접속해 스크립트와 Docker 서비스 설정을 순서대로 설치하고, 현재 실행 중인 서버에도 규칙을 적용합니다. 이 단계에서는 Docker를 재시작할 필요가 없습니다.

   ```bash
   sudo install -o root -g root -m 0755 ~/configure-imds-access.sh /usr/local/sbin/configure-imds-access.sh
   sudo install -D -o root -g root -m 0644 ~/10-imds-access.conf /etc/systemd/system/docker.service.d/10-imds-access.conf
   sudo systemctl daemon-reload
   sudo /usr/local/sbin/configure-imds-access.sh
   ```

3. Docker 시작 전후에 스크립트가 등록됐는지, 현재 방화벽에서 차단 규칙이 먼저 적용되는지 확인합니다.

   ```bash
   systemctl show docker.service -p ExecStartPre -p ExecStartPost
   sudo iptables -S FORWARD
   sudo iptables -S DOCKER-USER
   sudo iptables -S AEP-IMDS
   ```

   - `ExecStartPre`와 `ExecStartPost` 양쪽에 `/usr/local/sbin/configure-imds-access.sh`가 보여야 합니다.
   - `FORWARD`의 첫 규칙은 `DOCKER-USER`로, `DOCKER-USER`의 첫 규칙은 `169.254.169.254/32`로 향하는 패킷을 `AEP-IMDS`로 보냅니다. 이전의 `! -i br-aep-dev` 차단 규칙이 남아 있으면 운영 앱도 차단됩니다.
   - `AEP-IMDS`는 `br-aep-dev`와 `br-aep-prod`에서 온 패킷만 `RETURN`으로 기존 규칙에 넘기고 나머지는 `DROP`합니다.

4. 앱 배포 후 `docker inspect <실행 중인 앱 이름> --format '{{json .NetworkSettings.Networks}}'`로 전용 네트워크 이름을 확인합니다. `docker network inspect <전용 네트워크 이름>`에서 `Options`와 `Containers`를 확인합니다. `br-aep-dev`에는 `app-dev`만, `br-aep-prod`에는 실행 중인 `app-prod-blue` 또는 `app-prod-green`만 연결합니다. 전환 중에는 두 운영 앱이 함께 연결될 수 있습니다. Nginx는 공통 네트워크만 사용합니다.

5. 다음 정기 점검에서 EC2를 재부팅한 뒤 `systemctl is-active docker`가 `active`인지 확인하고, 3단계의 명령을 다시 실행해 방화벽 규칙과 순서가 복원됐는지 확인합니다.

### 환경 변수 추가

1. 공유받은 pem으로 서버에 접속합니다. (`ssh -i aepisode-ec2.pem ubuntu@<서버 IP>`)
2. `~/aepisode/deploy/env/`의 `dev.env`, `prod.env`에 값을 추가합니다.
3. 그다음 PR을 머지합니다. 배포될 때 새 값이 적용됩니다.

- `env/*.env.example`에는 변수 이름만 추가하고, 실제 값은 레포에 올리지 않습니다.
- 값이 없으면 앱이 켜지지 않아 배포가 실패합니다. (기존 버전은 유지)
- JWT 연동 코드 머지 전 `openssl rand -base64 32`로 개발·운영 환경별 키를 따로 생성하고 각 환경 변수 파일의 `JWT_SECRET`에 설정합니다. 운영 Blue-Green 컨테이너는 동일한 운영 키를 사용해야 하며, 일반 배포마다 키를 변경하면 기존 JWT의 서명 검증에 실패합니다.
- `OPENAI_API_KEY`는 대본을 만들고 내용을 확인할 때 씁니다. 없어도 앱은 켜지지만 대본을 만들 수 없습니다. 개발·운영 키를 따로 발급합니다. 하루 대본 횟수는 `SCRIPT_DAILY_LIMIT`로 바꿀 수 있으며, 없으면 5번입니다.
- Apple 로그인은 기본 비활성화 상태이며, 활성화 시 `APPLE_LOGIN_ENABLED=true`와 예시 파일의 Apple 인증 정보를 설정합니다. `APPLE_PRIVATE_KEY`에는 PEM 형식의 개인 키를 넣고, `APPLE_REFRESH_TOKEN_ENCRYPTION_KEY`에는 `openssl rand -base64 32`로 환경별로 따로 생성한 키를 설정합니다. 암호화 키를 임의로 변경하면 저장된 Apple Refresh Token을 복호화할 수 없으므로 배포마다 재생성하지 않습니다.
- `APPLE_CLIENT_ID`에는 iOS 앱의 Bundle ID를 설정하고, `APPLE_PRIVATE_KEY`에는 `.p8` 파일의 실제 PEM 내용을 줄바꿈을 `\n`으로 바꾼 한 줄의 값으로 설정합니다. 예: `APPLE_PRIVATE_KEY='-----BEGIN PRIVATE KEY-----\n<개인 키 본문>\n-----END PRIVATE KEY-----'`.
- 기존 CD는 서버의 환경 변수 파일을 보존하고 Docker Compose의 `env_file`로 읽으므로 Apple 인증 정보를 GitHub Secrets에 추가할 필요가 없습니다. 먼저 dev에서 연동을 확인하고 운영 배포 승인 전에 prod 값을 설정합니다.

## 🔐 HTTPS

인증서 2개를 따로 받고, 각각 따로 켜집니다. 한쪽에 문제가 있어도 다른 쪽과 HTTP, 배포에는 영향이 없습니다.

| 인증서 이름 | 주소 | 유효기간 | 켜지는 설정 |
| --- | --- | --- | --- |
| `aepisode-domain` | `api.aepisod.com`, `dev-api.aepisod.com` (1개에 함께) | 90일 (Let's Encrypt 기본값. 2027-02-10부터 64일, 2028-02부터 45일로 줄어듦) | `conf.d/https-domain/` |
| `aepisode` | 서버 IP | 6일 | `conf.d/https/` |

- 인증서는 서버의 `/etc/letsencrypt`에만 있습니다. nginx 컨테이너는 이 폴더를 읽기 전용으로 연결해 씁니다.
- `nginx/https.conf`, `nginx/https-domain.conf`, `nginx/https-domain-redirect.inc`는 그대로는 쓰이지 않습니다. `deploy.sh`(배포 때)와 `https.sh`(인증서를 받거나 갱신한 뒤)가 인증서로 nginx 검사를 통과할 때만 `conf.d/` 아래로 복사해 켭니다.
- 인증서 문제(없음, 깨짐, 키 불일치)면 그 인증서의 HTTPS만 끄고 배포는 그대로 진행합니다. 켜져 있다가 꺼지면 배포 로그에 경고가 남습니다. 인증서가 아닌 nginx 설정 오류는 배포를 실패로 끝내고 이전 설정(HTTPS 포함)을 유지합니다.
- 도메인 인증서가 켜지면 도메인의 HTTP 요청은 HTTPS로 이동합니다 (308, 인증서 확인 경로는 제외). 서버 IP의 HTTP는 그대로 둡니다.
- `conf.d/https/`, `conf.d/https-domain/`은 `default.conf`가 읽기 때문에, 이전 버전으로 되돌려도 남은 HTTPS 설정 때문에 배포가 막히지 않습니다. (도메인 HTTPS 이전 버전으로 되돌리면 도메인 HTTPS만 꺼집니다)
- 갱신 후 nginx 반영 훅(`certbot/reload-nginx.sh`)은 두 인증서에 함께 쓰입니다. certbot은 처음 발급할 때도 이 훅을 실행하므로, 발급하면 바로 HTTPS가 켜집니다.

### 도메인 인증서 발급 (1회, 서버에서)

먼저 이 내용이 들어간 버전으로 배포가 한 번 돼 있어야 하고, DNS에 두 도메인이 서버 IP로 연결돼 있어야 합니다 (Cloudflare, A 레코드, 프록시 끔).

```bash
# 1) 테스트 서버(staging)로 먼저 발급해 보기 (발급 제한에 걸리지 않음)
#    훅이 실행되지만 신뢰할 수 없는 인증서라 HTTPS 확인은 4번에서 한다
sudo certbot certonly --staging --webroot -w /var/www/certbot \
  --cert-name aepisode-domain -d api.aepisod.com -d dev-api.aepisod.com \
  --agree-tos --register-unsafely-without-email --non-interactive

# 2) 문제없으면 staging 인증서를 지우고 HTTPS를 다시 맞춘다 (delete는 훅을 실행하지 않음)
sudo certbot delete --cert-name aepisode-domain && ~/aepisode/deploy/https.sh

# 3) 실제 발급 (훅이 실행되어 도메인 HTTPS가 켜진다)
sudo certbot certonly --webroot -w /var/www/certbot \
  --cert-name aepisode-domain -d api.aepisod.com -d dev-api.aepisod.com \
  --agree-tos --register-unsafely-without-email --non-interactive

# 4) 확인
curl -sI https://dev-api.aepisod.com/swagger-ui/index.html
curl -sI http://dev-api.aepisod.com/   # 308 → https
sudo certbot renew --dry-run
```

- 갱신 시점은 certbot 기본값(인증 기관이 알려주는 시점, 보통 유효기간의 약 2/3)을 그대로 씁니다.
- certbot 설치와 훅 설치는 아래 IP 인증서 1·2번에서 이미 했습니다. 새 서버라면 그 두 단계를 먼저 합니다.

### IP 인증서 (처음 발급했던 방법, 새 서버에서만)

```bash
# 1) certbot 설치 (apt 버전은 IP 인증서를 지원하지 않음, 5.4 이상 필요)
sudo snap install --classic certbot
sudo ln -sf /snap/bin/certbot /usr/bin/certbot
certbot --version

# 2) 갱신 후 nginx 반영 훅 설치
sudo install -D -m 755 -o root -g root ~/aepisode/deploy/certbot/reload-nginx.sh \
  /etc/letsencrypt/renewal-hooks/deploy/aepisode-reload-nginx.sh

# 3) 테스트 서버(staging)로 먼저 발급해 보기
sudo mkdir -p /var/www/certbot
sudo certbot certonly --staging --webroot -w /var/www/certbot \
  --cert-name aepisode --ip-address <서버 IP> --preferred-profile shortlived \
  --agree-tos --register-unsafely-without-email --non-interactive

# 4) 문제없으면 staging 인증서를 지우고 실제 발급 (발급하면 훅이 실행되어 HTTPS가 켜진다)
sudo certbot delete --cert-name aepisode && ~/aepisode/deploy/https.sh
sudo certbot certonly --webroot -w /var/www/certbot \
  --cert-name aepisode --ip-address <서버 IP> --preferred-profile shortlived \
  --agree-tos --register-unsafely-without-email --non-interactive
```

- 6일 인증서에 맞게 갱신 시점을 정합니다: `/etc/letsencrypt/renewal/aepisode.conf`의 `[renewalparams]` 위에 `renew_before_expiry = 4 days` 추가
- 갱신 확인: `sudo certbot renew --dry-run` (snap이 하루 두 번 자동 갱신을 돌립니다: `systemctl list-timers | grep certbot`)

### IP 인증서 정리 (앱이 모두 도메인으로 옮긴 뒤)

```bash
# 인증서를 지우고 바로 HTTPS를 다시 맞춘다 (IP HTTPS가 꺼진다는 경고가 한 번 나오는 것은 정상)
sudo certbot delete --cert-name aepisode && ~/aepisode/deploy/https.sh
```

- 그다음 저장소 변수 `HTTPS_CHECK`를 지우거나 `false`로 바꿉니다.
- 두 명령은 꼭 이어서 실행합니다. 인증서만 지운 상태에서 nginx가 다시 시작되면 없는 인증서를 찾다가 켜지지 않습니다.
- 서버 IP의 HTTP(`/`, `/dev/`)는 남아 있습니다. 닫을지는 따로 정합니다.
- 되돌리기: 위 "IP 인증서" 4번으로 다시 발급하면 IP HTTPS가 켜집니다.

### 갱신 실패 알림

`.github/workflows/cert-check.yml`이 매일 인증서 남은 기간과 신뢰 여부를 확인합니다. 남은 기간이 전체 유효기간의 1/4(최소 3일)보다 짧거나 HTTPS 응답이 없으면 실패합니다 (GitHub 실패 메일).

| 저장소 변수 | 확인 대상 |
| --- | --- |
| `DOMAIN_HTTPS_CHECK` = `true` | `api.aepisod.com`, `dev-api.aepisod.com` (도메인 인증서) |
| `HTTPS_CHECK` = `true` | 서버 IP (IP 인증서). 서버 주소는 기존 `DEPLOY_HOST` 시크릿을 쓰고 로그에 남기지 않습니다 |

- 인증서를 받은 뒤 해당 변수를 `true`로 설정하면 확인을 시작합니다. (Settings → Secrets and variables → Actions → Variables)

### 도메인 연결을 되돌리려면

```bash
sudo certbot delete --cert-name aepisode-domain && ~/aepisode/deploy/https.sh
```

- 도메인 HTTPS와 HTTP → HTTPS 이동이 꺼지고, 도메인 HTTP와 서버 IP는 그대로 동작합니다.
- 도메인 자체를 끊으려면 Cloudflare에서 `api`, `dev-api` A 레코드를 지웁니다.

### 인증서에 문제가 생기면

- 인증서가 없거나 깨져 있으면 다음 배포(또는 `./https.sh`)에서 그 인증서의 HTTPS만 꺼집니다. 배포는 막히지 않습니다.
- 다시 발급하면 훅이 HTTPS를 켭니다. 훅 없이 고쳤다면 `~/aepisode/deploy/https.sh`를 실행합니다.
