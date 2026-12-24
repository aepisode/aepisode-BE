# HTTP(80)와 HTTPS(443) server가 함께 쓰는 프록시 설정
# (.conf가 아니라서 nginx가 따로 읽지 않고, server 안에서 include할 때만 쓰인다)

# deploy.sh가 이 파일을 바꿔 prod blue/green을 전환한다
include /etc/nginx/conf.d/upstream/prod.inc;
set $dev_upstream http://app-dev:8080;

proxy_set_header Host $host;
proxy_set_header X-Real-IP $remote_addr;
# 앱 앞의 프록시는 이 nginx 하나라서, 클라이언트가 보낸 값은 모두 덮어쓰거나 지운다 (빈 값이면 헤더를 보내지 않는다)
# 앱은 이 헤더로 요청 주소와 클라이언트 IP를 정한다 (forward-headers-strategy: framework)
proxy_set_header X-Forwarded-For $remote_addr;
proxy_set_header X-Forwarded-Proto $scheme;
proxy_set_header Forwarded "";
proxy_set_header X-Forwarded-Ssl "";
proxy_set_header X-Forwarded-Host $host;
proxy_set_header X-Forwarded-Port $server_port;
proxy_set_header X-Forwarded-Prefix $forwarded_prefix;
proxy_connect_timeout 5s;
proxy_read_timeout 120s;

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
