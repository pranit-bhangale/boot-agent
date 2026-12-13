#!/usr/bin/env sh
set -eu

KEY_DIR="$(cd "$(dirname "$0")/../.." && pwd)/key"
CERT_DIR="$(cd "$(dirname "$0")/.." && pwd)/nginx/certs"

mkdir -p "$KEY_DIR" "$CERT_DIR"

if [ ! -f "$KEY_DIR/private_key.pem" ]; then
  openssl genpkey -algorithm RSA -pkeyopt rsa_keygen_bits:2048 -out "$KEY_DIR/private_key.pem"
  openssl rsa -pubout -in "$KEY_DIR/private_key.pem" -out "$KEY_DIR/public_key.pem"
  chmod 600 "$KEY_DIR/private_key.pem"
  chmod 644 "$KEY_DIR/public_key.pem"
  echo "Generated RSA JWT keys in $KEY_DIR"
fi

if [ ! -f "$CERT_DIR/tls.key" ]; then
  openssl req -x509 -nodes -newkey rsa:2048 -days 365 \
    -subj "/CN=localhost" \
    -keyout "$CERT_DIR/tls.key" \
    -out "$CERT_DIR/tls.crt"
  chmod 600 "$CERT_DIR/tls.key"
  echo "Generated self-signed TLS certificate in $CERT_DIR"
fi
