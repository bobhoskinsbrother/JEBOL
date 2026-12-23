#!/bin/sh
set -eu

out="${1:-$(cd "$(dirname "$0")/.." && pwd)/src/testFixtures/resources/org/jebol/tls}"
work="$(mktemp -d)"
trap 'rm -rf "$work"' EXIT
cd "$work"

from=20260101000000Z
until=20460101000000Z
serving="extendedKeyUsage=serverAuth"
signing="basicConstraints=critical,CA:TRUE
keyUsage=critical,keyCertSign,cRLSign"
localhost="basicConstraints=critical,CA:FALSE
subjectAltName=DNS:localhost,IP:127.0.0.1"

key() { openssl genpkey -algorithm RSA -pkeyopt "rsa_keygen_bits:$2" -out "$1-key.pem" 2>/dev/null; }

certificate() {
    name=$1; subject=$2; issuer=$3; key=$4; extensions=$5
    openssl req -new -key "$key-key.pem" -subj "/CN=$subject" -out "$name.csr"
    printf '%s\n' "$extensions" > "$name.ext"
    if [ "$issuer" = self ]; then
        openssl x509 -req -in "$name.csr" -key "$key-key.pem" -extfile "$name.ext" \
            -not_before $from -not_after $until -out "$name.pem" 2>/dev/null
    else
        openssl x509 -req -in "$name.csr" -CA "$issuer.pem" -CAkey "$issuer-key.pem" -CAcreateserial \
            -extfile "$name.ext" -not_before $from -not_after $until -out "$name.pem" 2>/dev/null
    fi
}

key purpose-root 2048
certificate purpose-root purpose-root self purpose-root "$signing"
key server 2048

certificate for-a-client localhost purpose-root server "$localhost
extendedKeyUsage=clientAuth,emailProtection"
certificate for-any-purpose localhost purpose-root server "$localhost
extendedKeyUsage=anyExtendedKeyUsage"
certificate for-no-purpose-said localhost purpose-root server "$localhost"
certificate with-an-unknown-critical-extension localhost purpose-root server "$localhost
$serving
1.3.6.1.4.1.99999.1=critical,ASN1:UTF8String:unknown"
certificate with-an-unknown-extension localhost purpose-root server "$localhost
$serving
1.3.6.1.4.1.99999.1=ASN1:UTF8String:unknown"

through() {
    authority=$1; leaf=$2; extensions=$3
    key "$authority" "${4:-2048}"
    certificate "$authority" "$authority" purpose-root "$authority" "$extensions"
    certificate "$leaf" localhost "$authority" server "$localhost
$serving"
}

through mail-authority from-a-mail-authority "$signing
extendedKeyUsage=emailProtection"
through server-authority from-a-server-authority "$signing
extendedKeyUsage=serverAuth,clientAuth"
through authority-that-may-not-sign from-one-that-may-not-sign "basicConstraints=critical,CA:TRUE
keyUsage=critical,digitalSignature"
through authority-for-another-name from-one-for-another-name "$signing
nameConstraints=critical,permitted;DNS:allowed.test"
through authority-of-a-weak-key from-one-of-a-weak-key "$signing" 512

for each in purpose-root for-a-client for-any-purpose for-no-purpose-said with-an-unknown-critical-extension \
        with-an-unknown-extension mail-authority from-a-mail-authority server-authority from-a-server-authority \
        authority-that-may-not-sign from-one-that-may-not-sign authority-for-another-name \
        from-one-for-another-name authority-of-a-weak-key from-one-of-a-weak-key; do
    cp "$each.pem" "$out/$each.pem"
done
