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

## 🔙 되돌리기

이전 태그로 다시 배포하면 됩니다.

```bash
./deploy.sh prod <이전 태그>
```

## 🧪 로컬에서 테스트

```bash
docker build -t aepisode-be:local .
cd deploy
# env/prod.env, env/dev.env를 로컬 DB 값으로 만든 뒤
IMAGE=aepisode-be PULL=0 ./deploy.sh prod local
```
