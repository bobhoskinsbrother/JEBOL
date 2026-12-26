#!/bin/sh
set -eu

carried="$(cd "$(dirname "$0")/.." && pwd)/src/testFixtures/resources/org/jebol/tls"
work="$(mktemp -d)"
trap 'rm -rf "$work"' EXIT
cd "$work"

openssl genpkey -algorithm EC -pkeyopt ec_paramgen_curve:P-256 -out root-key.pem 2>/dev/null
openssl req -new -key root-key.pem -subj "/CN=jebol-suite-sites-root" -out root.csr
printf 'basicConstraints=critical,CA:TRUE\nkeyUsage=critical,keyCertSign,cRLSign\n' > root.ext
openssl x509 -req -in root.csr -key root-key.pem -extfile root.ext \
    -not_before 20260101000000Z -not_after 20460101000000Z -out suite-sites-root.pem

openssl genpkey -algorithm EC -pkeyopt ec_paramgen_curve:P-256 -out sites-key.pem 2>/dev/null
openssl req -new -key sites-key.pem -subj "/CN=jebol-suite-sites" -out sites.csr
printf 'basicConstraints=critical,CA:FALSE\nextendedKeyUsage=serverAuth\nsubjectAltName=DNS:github.com,DNS:raw.githubusercontent.com\n' > sites.ext
openssl x509 -req -in sites.csr -CA suite-sites-root.pem -CAkey root-key.pem -CAcreateserial \
    -extfile sites.ext -not_before 20260101000000Z -not_after 20460101000000Z -out suite-sites.pem

openssl pkcs8 -topk8 -nocrypt -in sites-key.pem -out suite-sites-key.pem
cp suite-sites-root.pem suite-sites.pem suite-sites-key.pem "$carried/"
