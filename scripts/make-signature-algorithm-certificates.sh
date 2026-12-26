#!/bin/sh
set -eu

out="$(cd "$(dirname "$0")/.." && pwd)/src/testFixtures/resources/dev/jebol/tls"
mkdir -p "$out"
work="$(mktemp -d)"
trap 'rm -rf "$work"' EXIT
cd "$work"

from=20260101000000Z
until=20460101000000Z
leaf_until=20360101000000Z

printf 'basicConstraints=critical,CA:TRUE\nkeyUsage=critical,keyCertSign,cRLSign\n' > authority.ext
printf 'basicConstraints=critical,CA:FALSE\nextendedKeyUsage=serverAuth\nsubjectAltName=DNS:localhost,IP:127.0.0.1\n' > leaf.ext

certify() {
    name=$1; subject=$2; key=$3; issuer=$4; issuer_key=$5; ext=$6; not_after=$7; shift 7
    openssl req -new -key "$key" -subj "/CN=$subject" -out "$name.csr"
    if [ "$issuer" = self ]; then
        openssl x509 -req -in "$name.csr" -key "$key" -extfile "$ext" "$@" \
            -not_before $from -not_after "$not_after" -out "$name.pem"
    else
        openssl x509 -req -in "$name.csr" -CA "$issuer" -CAkey "$issuer_key" -CAcreateserial \
            -extfile "$ext" "$@" -not_before $from -not_after "$not_after" -out "$name.pem"
    fi
}

openssl genpkey -algorithm EC -pkeyopt ec_paramgen_curve:P-384 -out ec-root-key.pem 2>/dev/null
certify ec-root ec-root ec-root-key.pem self - authority.ext $until -sha384
openssl genpkey -algorithm EC -pkeyopt ec_paramgen_curve:P-256 -out ec-intermediate-key.pem 2>/dev/null
certify ec-intermediate ec-intermediate ec-intermediate-key.pem ec-root.pem ec-root-key.pem authority.ext $until -sha384
openssl genpkey -algorithm EC -pkeyopt ec_paramgen_curve:P-256 -out ecdsa-leaf-key.pem 2>/dev/null
certify ecdsa-signed localhost ecdsa-leaf-key.pem ec-intermediate.pem ec-intermediate-key.pem leaf.ext $leaf_until -sha256

openssl genpkey -algorithm EC -pkeyopt ec_paramgen_curve:P-521 -out p521-root-key.pem 2>/dev/null
certify p521-root p521-root p521-root-key.pem self - authority.ext $until -sha512
certify p521-signed localhost ecdsa-leaf-key.pem p521-root.pem p521-root-key.pem leaf.ext $leaf_until -sha512

openssl genpkey -algorithm RSA -pkeyopt rsa_keygen_bits:2048 -out rsa-root-key.pem 2>/dev/null
certify rsa-root rsa-root rsa-root-key.pem self - authority.ext $until -sha256
openssl genpkey -algorithm RSA -pkeyopt rsa_keygen_bits:2048 -out rsa-leaf-key.pem 2>/dev/null
certify sha384-signed localhost rsa-leaf-key.pem rsa-root.pem rsa-root-key.pem leaf.ext $leaf_until -sha384
certify sha512-signed localhost rsa-leaf-key.pem rsa-root.pem rsa-root-key.pem leaf.ext $leaf_until -sha512
certify pss-signed localhost rsa-leaf-key.pem rsa-root.pem rsa-root-key.pem leaf.ext $leaf_until \
    -sha256 -sigopt rsa_padding_mode:pss -sigopt rsa_pss_saltlen:digest

for each in ec-root ec-intermediate ecdsa-signed p521-root p521-signed rsa-root sha384-signed sha512-signed pss-signed; do
    cp "$each.pem" "$out/$each.pem"
done
