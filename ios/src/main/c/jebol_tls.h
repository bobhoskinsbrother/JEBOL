#pragma once
#include <stdint.h>

enum {
    JEBOL_TLS_VERIFY = 1,
    JEBOL_TLS_READY = 2,
    JEBOL_TLS_FAILED = 3,
    JEBOL_TLS_ACCEPTED = 4
};

enum {
    JEBOL_TLS_FAILED_TO_CONNECT = 1,
    JEBOL_TLS_FAILED_TO_SHAKE_HANDS = 2
};

#define JEBOL_TLS_UNUSABLE_IDENTITY (-1000000)

int32_t jebol_tls_available(void);
int32_t jebol_tls_events_descriptor(void);
int32_t jebol_tls_next_event(void *four_numbers);
int32_t jebol_tls_connect(const void *ipv4, int32_t port, const void *host, int32_t host_length, void *descriptor);
int32_t jebol_tls_listen(const void *ipv4, int32_t port, const void *pkcs12, int32_t pkcs12_length,
    const void *password, int32_t password_length, int32_t intermediates, const void *lengths, const void *encoded);
int32_t jebol_tls_listener_port(int32_t id);
int32_t jebol_tls_chain_count(int32_t id);
int32_t jebol_tls_chain_length(int32_t id, int32_t at);
int32_t jebol_tls_chain_copy(int32_t id, int32_t at, void *out, int32_t capacity);
void jebol_tls_answer(int32_t id, int32_t trusted);
int32_t jebol_tls_failure_text(int32_t id, void *out, int32_t capacity);
int32_t jebol_tls_ends(int32_t id, void *four_numbers);
void jebol_tls_close(int32_t id);
int32_t jebol_tls_system_trusts(int32_t count, const void *lengths, const void *encoded);
