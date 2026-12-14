#pragma once
#include <stdint.h>
#include <string.h>
#include <sys/utsname.h>

static int32_t jebol_system_name(void *out, int32_t capacity) {
    struct utsname named;
    if (uname(&named) != 0) return -1;
    size_t length = strlen(named.sysname);
    if (length > (size_t) capacity) return -1;
    memcpy(out, named.sysname, length);
    return (int32_t) length;
}

#include <errno.h>
#include <iconv.h>

static int32_t jebol_iconv_has(void *name) {
    iconv_t converter = iconv_open("UTF-8", (const char *) name);
    if (converter == (iconv_t) -1) return 0;
    iconv_close(converter);
    return 1;
}

static int32_t jebol_iconv(void *to, void *from, void *in, int32_t inLength, void *out, int32_t outCapacity,
        void *replacement, int32_t replacementLength, int32_t fromUtf8) {
    iconv_t converter = iconv_open((const char *) to, (const char *) from);
    if (converter == (iconv_t) -1) return -1;
    char *source = (char *) in;
    size_t sourceLeft = (size_t) inLength;
    char *target = (char *) out;
    size_t targetLeft = (size_t) outCapacity;
    while (sourceLeft > 0) {
        if (iconv(converter, &source, &sourceLeft, &target, &targetLeft) != (size_t) -1) break;
        if (errno == E2BIG || targetLeft < (size_t) replacementLength) {
            iconv_close(converter);
            return -2;
        }
        memcpy(target, replacement, (size_t) replacementLength);
        target += replacementLength;
        targetLeft -= (size_t) replacementLength;
        source++;
        sourceLeft--;
        while (fromUtf8 && sourceLeft > 0 && (((unsigned char) *source) & 0xC0) == 0x80) {
            source++;
            sourceLeft--;
        }
    }
    size_t flushed = iconv(converter, NULL, NULL, &target, &targetLeft);
    iconv_close(converter);
    if (flushed == (size_t) -1) return -2;
    return (int32_t) ((size_t) outCapacity - targetLeft);
}

#if defined(__APPLE__)
#include <CommonCrypto/CommonDigest.h>
#include <CommonCrypto/CommonHMAC.h>

typedef unsigned char *(*jebol_one_shot)(const void *, CC_LONG, unsigned char *);

static int jebol_apple_find(const char *name, jebol_one_shot *shot, CCHmacAlgorithm *keyed, int *length) {
    if (strcmp(name, "md5") == 0) { *shot = CC_MD5; *keyed = kCCHmacAlgMD5; *length = CC_MD5_DIGEST_LENGTH; return 1; }
    if (strcmp(name, "sha1") == 0) { *shot = CC_SHA1; *keyed = kCCHmacAlgSHA1; *length = CC_SHA1_DIGEST_LENGTH; return 1; }
    if (strcmp(name, "sha224") == 0) { *shot = CC_SHA224; *keyed = kCCHmacAlgSHA224; *length = CC_SHA224_DIGEST_LENGTH; return 1; }
    if (strcmp(name, "sha256") == 0) { *shot = CC_SHA256; *keyed = kCCHmacAlgSHA256; *length = CC_SHA256_DIGEST_LENGTH; return 1; }
    if (strcmp(name, "sha384") == 0) { *shot = CC_SHA384; *keyed = kCCHmacAlgSHA384; *length = CC_SHA384_DIGEST_LENGTH; return 1; }
    if (strcmp(name, "sha512") == 0) { *shot = CC_SHA512; *keyed = kCCHmacAlgSHA512; *length = CC_SHA512_DIGEST_LENGTH; return 1; }
    return 0;
}

static int32_t jebol_digest(void *name, void *data, int32_t count, void *out) {
    jebol_one_shot shot; CCHmacAlgorithm keyed; int length;
    if (!jebol_apple_find((const char *) name, &shot, &keyed, &length)) return -1;
    shot(data, (CC_LONG) count, (unsigned char *) out);
    return length;
}

static int32_t jebol_keyed_digest(void *name, void *key, int32_t keyLength, void *data, int32_t count, void *out) {
    jebol_one_shot shot; CCHmacAlgorithm keyed; int length;
    if (!jebol_apple_find((const char *) name, &shot, &keyed, &length)) return -1;
    CCHmac(keyed, key, (size_t) keyLength, data, (size_t) count, out);
    return length;
}

#else
#include <openssl/evp.h>
#include <openssl/hmac.h>

static const EVP_MD *jebol_openssl_find(const char *name) {
    if (strcmp(name, "md5") == 0) return EVP_get_digestbyname("MD5");
    if (strcmp(name, "sha1") == 0) return EVP_get_digestbyname("SHA1");
    if (strcmp(name, "sha224") == 0) return EVP_get_digestbyname("SHA224");
    if (strcmp(name, "sha256") == 0) return EVP_get_digestbyname("SHA256");
    if (strcmp(name, "sha384") == 0) return EVP_get_digestbyname("SHA384");
    if (strcmp(name, "sha512") == 0) return EVP_get_digestbyname("SHA512");
    return NULL;
}

static int32_t jebol_digest(void *name, void *data, int32_t count, void *out) {
    const EVP_MD *found = jebol_openssl_find((const char *) name);
    unsigned int length = 0;
    if (found == NULL || EVP_Digest(data, (size_t) count, (unsigned char *) out, &length, found, NULL) != 1) return -1;
    return (int32_t) length;
}

static int32_t jebol_keyed_digest(void *name, void *key, int32_t keyLength, void *data, int32_t count, void *out) {
    const EVP_MD *found = jebol_openssl_find((const char *) name);
    unsigned int length = 0;
    if (found == NULL || HMAC(found, key, keyLength, (const unsigned char *) data, (size_t) count,
            (unsigned char *) out, &length) == NULL) return -1;
    return (int32_t) length;
}
#endif
