# 모든 server가 함께 쓰는 프록시 헤더 (IP, api, dev-api / HTTP, HTTPS)
# (.conf가 아니라서 nginx가 따로 읽지 않고, server 안에서 include할 때만 쓰인다)

proxy_set_header Host $host;
proxy_set_header X-Real-IP $remote_addr;
# 앱 앞의 프록시는 이 nginx 하나라서, 클라이언트가 보낸 값은 모두 덮어쓰거나 지운다 (빈 값이면 헤더를 보내지 않는다)
# 앱은 이 헤더로 요청 주소와 클라이언트 IP를 정한다 (forward-headers-strategy: framework)
# X-Forwarded-Prefix는 주소마다 달라서 각 파일(app.inc, api.inc, dev-api.inc)에서 정한다
proxy_set_header X-Forwarded-For $remote_addr;
proxy_set_header X-Forwarded-Proto $scheme;
proxy_set_header Forwarded "";
proxy_set_header X-Forwarded-Ssl "";
proxy_set_header X-Forwarded-Host $host;
proxy_set_header X-Forwarded-Port $server_port;
proxy_connect_timeout 5s;
proxy_read_timeout 120s;
