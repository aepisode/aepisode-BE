# api.aepisod.com → 운영 서버만 (HTTP, HTTPS 공통)

# deploy.sh가 이 파일을 바꿔 prod blue/green을 전환한다
include /etc/nginx/conf.d/upstream/prod.inc;

include /etc/nginx/conf.d/proxy.inc;
proxy_set_header X-Forwarded-Prefix "";

location ~ ^/actuator {
  return 404;
}

location / {
  proxy_pass $prod_upstream;
}
