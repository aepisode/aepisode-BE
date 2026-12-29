# 도메인 HTTP(80) → HTTPS 이동. 이 파일은 conf.d 밖에 있어서 그대로는 쓰이지 않는다
# 도메인 인증서가 켜질 때 deploy.sh·https.sh가 conf.d/https-domain/redirect.inc로 복사하고, default.conf의 도메인 server가 읽는다
# 인증서 발급·갱신 확인 경로는 HTTP로 둔다. 308은 POST 등의 메서드와 본문을 그대로 유지한다
if ($request_uri !~ "^/\.well-known/acme-challenge/") {
  return 308 https://$host$request_uri;
}
