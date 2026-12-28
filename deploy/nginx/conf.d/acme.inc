# Let's Encrypt 인증서 발급·갱신 확인용 (certbot이 서버의 /var/www/certbot에 파일을 만든다)
location ^~ /.well-known/acme-challenge/ {
  root /var/www/certbot;
  default_type text/plain;
}
