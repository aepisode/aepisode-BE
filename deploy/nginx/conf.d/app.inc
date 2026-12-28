# 서버 IP로 들어온 요청 (HTTP, HTTPS 공통). 앱이 도메인으로 옮길 때까지 유지한다
# / → 운영, /dev/ → 개발

# deploy.sh가 이 파일을 바꿔 prod blue/green을 전환한다
include /etc/nginx/conf.d/upstream/prod.inc;
set $dev_upstream http://app-dev:8080;

include /etc/nginx/conf.d/proxy.inc;
proxy_set_header X-Forwarded-Prefix $forwarded_prefix;

# actuator는 외부에 공개하지 않는다
location ~ ^/(dev/)?actuator {
  return 404;
}

# /dev/ → 개발 서버 (/dev 접두어를 떼고 전달)
location /dev/ {
  rewrite ^/dev/(.*)$ /$1 break;
  proxy_pass $dev_upstream;
}

location = /dev {
  return 301 /dev/;
}

# / → 운영 서버
location / {
  proxy_pass $prod_upstream;
}
