# dev-api.aepisod.com → 개발 서버만, 접두어 없이 (HTTP, HTTPS 공통)

set $dev_upstream http://app-dev:8080;

include /etc/nginx/conf.d/proxy.inc;
proxy_set_header X-Forwarded-Prefix "";

location ~ ^/actuator {
  return 404;
}

location / {
  proxy_pass $dev_upstream;
}
