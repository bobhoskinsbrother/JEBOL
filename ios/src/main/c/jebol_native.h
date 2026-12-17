#pragma once
#include <stdint.h>
#include <string.h>
#include <sys/utsname.h>
#include <unistd.h>
#if defined(__APPLE__)
#include <TargetConditionals.h>
#endif

static int32_t jebol_system_name(void *out, int32_t capacity) {
#if TARGET_OS_IOS
    const char *name = "iOS";
#else
    struct utsname named;
    if (uname(&named) != 0) return -1;
    const char *name = named.sysname;
#endif
    size_t length = strlen(name);
    if (length > (size_t) capacity) return -1;
    memcpy(out, name, length);
    return (int32_t) length;
}

static int64_t jebol_process_number(void) {
    return (int64_t) getpid();
}

#include <errno.h>
#include <stdlib.h>
#include <unistd.h>

static int32_t jebol_copy_name(const char *name, void *out, int32_t capacity) {
    size_t length = strlen(name);
    if (length == 0 || length > (size_t) capacity) return -1;
    memcpy(out, name, length);
    return (int32_t) length;
}

static int32_t jebol_zone_name(void *out, int32_t capacity) {
    const char *asked = getenv("TZ");
    if (asked != NULL && asked[0] != '\0') {
        return jebol_copy_name(asked[0] == ':' ? asked + 1 : asked, out, capacity);
    }
    char target[1024];
    ssize_t length = readlink("/etc/localtime", target, sizeof target - 1);
    if (length < 0) return -1;
    target[length] = '\0';
    const char *database = strstr(target, "zoneinfo/");
    if (database == NULL) return -1;
    return jebol_copy_name(database + strlen("zoneinfo/"), out, capacity);
}

#include <fcntl.h>
#include <sys/stat.h>

static int32_t jebol_file_stat(void *path, void *fields) {
    int64_t *out = (int64_t *) fields;
#if defined(__APPLE__)
    struct stat found;
    if (stat((const char *) path, &found) != 0) return -1;
    out[0] = found.st_mtimespec.tv_sec;
    out[1] = found.st_mtimespec.tv_nsec;
    out[2] = found.st_atimespec.tv_sec;
    out[3] = found.st_atimespec.tv_nsec;
    out[4] = found.st_birthtimespec.tv_sec;
    out[5] = found.st_birthtimespec.tv_nsec;
    out[6] = found.st_size;
#else
    struct statx found;
    if (statx(AT_FDCWD, (const char *) path, 0, STATX_BASIC_STATS | STATX_BTIME, &found) != 0) return -1;
    out[0] = found.stx_mtime.tv_sec;
    out[1] = found.stx_mtime.tv_nsec;
    out[2] = found.stx_atime.tv_sec;
    out[3] = found.stx_atime.tv_nsec;
    if (found.stx_mask & STATX_BTIME) {
        out[4] = found.stx_btime.tv_sec;
        out[5] = found.stx_btime.tv_nsec;
    } else {
        out[4] = out[0];
        out[5] = out[1];
    }
    out[6] = (int64_t) found.stx_size;
#endif
    return 0;
}

static int32_t jebol_write(int32_t descriptor, void *bytes, int32_t count) {
    const char *next = (const char *) bytes;
    int32_t left = count;
    while (left > 0) {
        ssize_t written = write(descriptor, next, (size_t) left);
        if (written < 0) {
            if (errno == EINTR) continue;
            return -1;
        }
        next += written;
        left -= (int32_t) written;
    }
    return count;
}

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
