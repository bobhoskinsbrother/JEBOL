#include "jebol_tls.h"

#if defined(__APPLE__)

#include <Block.h>
#include <CoreFoundation/CoreFoundation.h>
#include <Network/Network.h>
#include <Security/Security.h>
#include <arpa/inet.h>
#include <dispatch/dispatch.h>
#include <errno.h>
#include <fcntl.h>
#include <netinet/in.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/socket.h>
#include <unistd.h>

#define JEBOL_TLS_READ_ROOM 65536
#define JEBOL_TLS_FAILURE_ROOM 256
#define JEBOL_TLS_LISTEN_WAIT_SECONDS 10
#define JEBOL_TLS_HANDSHAKE_SECONDS 30

typedef struct jebol_tls_slot {
    int32_t id;
    int32_t listener_id;
    int is_listener;
    int closed;
    int ready;
    int failure_reported;
    char *host;
    nw_connection_t connection;
    nw_listener_t listener;
    dispatch_queue_t queue;
    dispatch_queue_t sending;
    dispatch_source_t readable;
    int theirs;
    int ours;
    sec_protocol_verify_complete_t complete;
    CFArrayRef chain;
    char failure[JEBOL_TLS_FAILURE_ROOM];
} jebol_tls_slot;

static dispatch_once_t started;
static dispatch_queue_t table;
static jebol_tls_slot **slots;
static int32_t slot_count;
static int32_t slot_capacity;
static int32_t (*events)[4];
static int32_t event_first;
static int32_t event_count;
static int32_t event_capacity;
static int wake[2] = {-1, -1};

static void keep_from_children(int descriptor, int nonblocking) {
    int flags = fcntl(descriptor, F_GETFL, 0);
    if (nonblocking && flags >= 0) fcntl(descriptor, F_SETFL, flags | O_NONBLOCK);
    fcntl(descriptor, F_SETFD, FD_CLOEXEC);
    int on = 1;
    setsockopt(descriptor, SOL_SOCKET, SO_NOSIGPIPE, &on, sizeof on);
}

static void start_once(void) {
    dispatch_once(&started, ^{
        table = dispatch_queue_create("org.jebol.tls.table", DISPATCH_QUEUE_SERIAL);
        if (pipe(wake) == 0) {
            for (int end = 0; end < 2; end++) {
                fcntl(wake[end], F_SETFL, fcntl(wake[end], F_GETFL, 0) | O_NONBLOCK);
                fcntl(wake[end], F_SETFD, FD_CLOEXEC);
            }
        }
    });
}

static int32_t add_slot(jebol_tls_slot *slot) {
    if (slot_count == slot_capacity) {
        int32_t grown = slot_capacity == 0 ? 16 : slot_capacity * 2;
        jebol_tls_slot **larger = realloc(slots, sizeof *slots * (size_t) grown);
        if (larger == NULL) return -ENOMEM;
        slots = larger;
        slot_capacity = grown;
    }
    slots[slot_count++] = slot;
    slot->id = slot_count;
    return slot->id;
}

static jebol_tls_slot *find_slot(int32_t id) {
    return id >= 1 && id <= slot_count ? slots[id - 1] : NULL;
}

static void push_event(int32_t kind, int32_t id, int32_t other, int32_t code) {
    if (event_first + event_count == event_capacity) {
        if (event_first > 0) {
            memmove(events, events + event_first, sizeof *events * (size_t) event_count);
            event_first = 0;
        } else {
            int32_t grown = event_capacity == 0 ? 32 : event_capacity * 2;
            int32_t (*larger)[4] = realloc(events, sizeof *events * (size_t) grown);
            if (larger == NULL) return;
            events = larger;
            event_capacity = grown;
        }
    }
    int32_t *event = events[event_first + event_count++];
    event[0] = kind;
    event[1] = id;
    event[2] = other;
    event[3] = code;
    char one = 1;
    if (wake[1] >= 0) (void) write(wake[1], &one, 1);
}

static void describe(nw_error_t error, char *out, size_t room) {
    snprintf(out, room, "the connection failed");
    if (error == NULL) return;
    CFErrorRef failure = nw_error_copy_cf_error(error);
    CFStringRef text = failure != NULL ? CFErrorCopyDescription(failure) : NULL;
    if (text == NULL || !CFStringGetCString(text, out, (CFIndex) room, kCFStringEncodingUTF8)) {
        snprintf(out, room, "error %d", nw_error_get_error_code(error));
    }
    if (text != NULL) CFRelease(text);
    if (failure != NULL) CFRelease(failure);
}

static CFArrayRef copy_sent_chain(sec_protocol_metadata_t metadata) {
    CFMutableArrayRef encoded = CFArrayCreateMutable(NULL, 0, &kCFTypeArrayCallBacks);
    sec_protocol_metadata_access_peer_certificate_chain(metadata, ^(sec_certificate_t certificate) {
        SecCertificateRef reference = sec_certificate_copy_ref(certificate);
        if (reference == NULL) return;
        CFDataRef der = SecCertificateCopyData(reference);
        CFRelease(reference);
        if (der != NULL) {
            CFArrayAppendValue(encoded, der);
            CFRelease(der);
        }
    });
    return encoded;
}

static int write_all(int descriptor, dispatch_data_t content) {
    __block int whole = 1;
    dispatch_data_apply(content, ^bool(dispatch_data_t region, size_t offset, const void *bytes, size_t size) {
        (void) region;
        (void) offset;
        size_t written = 0;
        while (written < size) {
            ssize_t now = write(descriptor, (const char *) bytes + written, size - written);
            if (now < 0 && errno == EINTR) continue;
            if (now <= 0) {
                whole = 0;
                return false;
            }
            written += (size_t) now;
        }
        return true;
    });
    return whole;
}

static void release_slot_objects(jebol_tls_slot *slot) {
    if (slot->complete != NULL) {
        slot->complete(false);
        Block_release(slot->complete);
        slot->complete = NULL;
    }
    if (slot->chain != NULL) {
        CFRelease(slot->chain);
        slot->chain = NULL;
    }
}

static void start_pump(jebol_tls_slot *slot) {
    nw_connection_t connection = slot->connection;
    nw_retain(connection);
    int theirs = slot->theirs;
    dispatch_queue_t receiving = slot->queue;
    __block void (^receive)(void) = NULL;
    receive = Block_copy(^{
        nw_connection_receive(connection, 1, JEBOL_TLS_READ_ROOM,
            ^(dispatch_data_t content, nw_content_context_t context, bool complete, nw_error_t error) {
                (void) context;
                if (slot->theirs < 0) return;
                if (content != NULL && !write_all(slot->theirs, content)) {
                    nw_connection_cancel(connection);
                    return;
                }
                if (complete || error != NULL) {
                    shutdown(slot->theirs, SHUT_WR);
                    return;
                }
                receive();
            });
    });
    receive();
    slot->readable = dispatch_source_create(DISPATCH_SOURCE_TYPE_READ, (uintptr_t) theirs, 0, slot->sending);
    dispatch_source_t readable = slot->readable;
    dispatch_source_set_event_handler(readable, ^{
        char buffer[JEBOL_TLS_READ_ROOM];
        ssize_t got = read(theirs, buffer, sizeof buffer);
        if (got < 0 && (errno == EAGAIN || errno == EINTR)) return;
        if (got > 0) {
            dispatch_data_t data = dispatch_data_create(buffer, (size_t) got, NULL, DISPATCH_DATA_DESTRUCTOR_DEFAULT);
            nw_connection_send(connection, data, NW_CONNECTION_DEFAULT_MESSAGE_CONTEXT, false, ^(nw_error_t error) {
                (void) error;
            });
            dispatch_release(data);
            return;
        }
        dispatch_source_cancel(readable);
        nw_retain(connection);
        nw_connection_send(connection, NULL, NW_CONNECTION_FINAL_MESSAGE_CONTEXT, true, ^(nw_error_t error) {
            (void) error;
            nw_connection_cancel(connection);
            nw_release(connection);
        });
    });
    dispatch_source_set_cancel_handler(readable, ^{
        dispatch_async(receiving, ^{
            Block_release(receive);
            close(slot->theirs);
            slot->theirs = -1;
            nw_release(connection);
            dispatch_release(slot->sending);
            dispatch_release(receiving);
        });
    });
    dispatch_resume(readable);
}

static void watch_state(jebol_tls_slot *slot) {
    nw_connection_set_state_changed_handler(slot->connection, ^(nw_connection_state_t state, nw_error_t error) {
        if (state == nw_connection_state_ready) {
            dispatch_async(table, ^{
                if (slot->closed || slot->ready) return;
                slot->ready = 1;
                if (slot->listener_id != 0) {
                    push_event(JEBOL_TLS_ACCEPTED, slot->listener_id, slot->id, slot->ours);
                } else {
                    push_event(JEBOL_TLS_READY, slot->id, 0, 0);
                }
            });
        } else if (state == nw_connection_state_failed
                || (state == nw_connection_state_waiting && error != NULL)) {
            struct { char text[JEBOL_TLS_FAILURE_ROOM]; } described;
            describe(error, described.text, sizeof described.text);
            int in_tls = error != NULL && nw_error_get_error_domain(error) == nw_error_domain_tls;
            int32_t posix = error != NULL && nw_error_get_error_domain(error) == nw_error_domain_posix
                ? nw_error_get_error_code(error) : 0;
            nw_connection_cancel(slot->connection);
            dispatch_async(table, ^{
                memcpy(slot->failure, described.text, sizeof slot->failure);
                if (slot->closed || slot->ready || slot->failure_reported || slot->listener_id != 0) return;
                slot->failure_reported = 1;
                push_event(JEBOL_TLS_FAILED, slot->id,
                    in_tls ? JEBOL_TLS_FAILED_TO_SHAKE_HANDS : JEBOL_TLS_FAILED_TO_CONNECT, posix);
            });
        } else if (state == nw_connection_state_cancelled) {
            dispatch_source_cancel(slot->readable);
            dispatch_async(table, ^{
                dispatch_release(slot->readable);
                slot->readable = NULL;
                release_slot_objects(slot);
                if (slot->listener_id != 0 && !slot->ready) close(slot->ours);
                nw_release(slot->connection);
                slot->connection = NULL;
            });
        }
    });
}

static jebol_tls_slot *make_connection_slot(int *ours) {
    int pair[2];
    if (socketpair(AF_UNIX, SOCK_STREAM, 0, pair) != 0) return NULL;
    keep_from_children(pair[0], 1);
    keep_from_children(pair[1], 0);
    jebol_tls_slot *slot = calloc(1, sizeof *slot);
    if (slot == NULL) {
        close(pair[0]);
        close(pair[1]);
        return NULL;
    }
    slot->ours = pair[0];
    slot->theirs = pair[1];
    slot->queue = dispatch_queue_create("org.jebol.tls.receiving", DISPATCH_QUEUE_SERIAL);
    slot->sending = dispatch_queue_create("org.jebol.tls.sending", DISPATCH_QUEUE_SERIAL);
    *ours = pair[0];
    return slot;
}

static int is_address(const char *host) {
    struct in_addr four;
    struct in6_addr six;
    return inet_pton(AF_INET, host, &four) == 1 || inet_pton(AF_INET6, host, &six) == 1;
}

int32_t jebol_tls_available(void) {
    return 1;
}

int32_t jebol_tls_events_descriptor(void) {
    start_once();
    return wake[0] >= 0 ? wake[0] : -EMFILE;
}

int32_t jebol_tls_next_event(void *four_numbers) {
    start_once();
    __block int32_t found = 0;
    dispatch_sync(table, ^{
        if (event_count == 0) {
            char drained[64];
            while (read(wake[0], drained, sizeof drained) > 0) {
            }
            return;
        }
        memcpy(four_numbers, events[event_first], sizeof events[0]);
        event_first++;
        event_count--;
        if (event_count == 0) event_first = 0;
        found = 1;
    });
    return found;
}

int32_t jebol_tls_connect(const void *ipv4, int32_t port, const void *host, int32_t host_length, void *descriptor) {
    start_once();
    int ours;
    jebol_tls_slot *slot = make_connection_slot(&ours);
    if (slot == NULL) return errno > 0 ? -errno : -ENOMEM;
    slot->host = strndup(host, (size_t) host_length);
    char address[INET_ADDRSTRLEN];
    inet_ntop(AF_INET, ipv4, address, sizeof address);
    char port_text[8];
    snprintf(port_text, sizeof port_text, "%d", (int) port);
    __block int32_t id = 0;
    dispatch_sync(table, ^{
        id = add_slot(slot);
    });
    if (id < 0) return id;
    nw_endpoint_t endpoint = nw_endpoint_create_host(address, port_text);
    nw_parameters_t parameters = nw_parameters_create_secure_tcp(^(nw_protocol_options_t tls) {
        sec_protocol_options_t options = nw_tls_copy_sec_protocol_options(tls);
        sec_protocol_options_set_min_tls_protocol_version(options, tls_protocol_version_TLSv12);
        if (!is_address(slot->host)) sec_protocol_options_set_tls_server_name(options, slot->host);
        sec_protocol_options_set_verify_block(options,
            ^(sec_protocol_metadata_t metadata, sec_trust_t trust, sec_protocol_verify_complete_t complete) {
                (void) trust;
                CFArrayRef chain = copy_sent_chain(metadata);
                sec_protocol_verify_complete_t kept = Block_copy(complete);
                dispatch_async(table, ^{
                    if (slot->closed) {
                        kept(false);
                        Block_release(kept);
                        if (chain != NULL) CFRelease(chain);
                        return;
                    }
                    slot->chain = chain;
                    slot->complete = kept;
                    push_event(JEBOL_TLS_VERIFY, slot->id, 0, 0);
                });
            }, slot->queue);
        sec_release(options);
    }, NW_PARAMETERS_DEFAULT_CONFIGURATION);
    free(slot->host);
    slot->host = NULL;
    slot->connection = nw_connection_create(endpoint, parameters);
    nw_release(endpoint);
    nw_release(parameters);
    nw_connection_set_queue(slot->connection, slot->queue);
    watch_state(slot);
    start_pump(slot);
    nw_connection_start(slot->connection);
    *(int32_t *) descriptor = ours;
    return id;
}

static void accept_connection(int32_t listener_id, nw_connection_t connection) {
    int ours;
    jebol_tls_slot *slot = make_connection_slot(&ours);
    if (slot == NULL) {
        nw_connection_cancel(connection);
        return;
    }
    nw_retain(connection);
    slot->connection = connection;
    slot->listener_id = listener_id;
    dispatch_sync(table, ^{
        add_slot(slot);
    });
    nw_connection_set_queue(connection, slot->queue);
    watch_state(slot);
    start_pump(slot);
    nw_connection_start(connection);
    dispatch_after(dispatch_time(DISPATCH_TIME_NOW, (int64_t) JEBOL_TLS_HANDSHAKE_SECONDS * NSEC_PER_SEC), table, ^{
        if (!slot->ready && slot->connection != NULL) nw_connection_cancel(slot->connection);
    });
}

static sec_identity_t import_identity(const void *pkcs12, int32_t pkcs12_length, const void *password,
        int32_t password_length, int32_t intermediates, const int32_t *lengths, const uint8_t *encoded,
        OSStatus *status) {
    CFDataRef data = CFDataCreate(NULL, pkcs12, pkcs12_length);
    CFStringRef passphrase = CFStringCreateWithBytes(NULL, password, password_length, kCFStringEncodingUTF8, false);
    const void *keys[] = {kSecImportExportPassphrase};
    const void *values[] = {passphrase};
    CFDictionaryRef options = CFDictionaryCreate(NULL, keys, values, 1, &kCFTypeDictionaryKeyCallBacks,
        &kCFTypeDictionaryValueCallBacks);
    CFArrayRef items = NULL;
    *status = SecPKCS12Import(data, options, &items);
    CFRelease(options);
    CFRelease(passphrase);
    CFRelease(data);
    if (*status != errSecSuccess || items == NULL || CFArrayGetCount(items) == 0) {
        if (*status == errSecSuccess) *status = errSecItemNotFound;
        if (items != NULL) CFRelease(items);
        return NULL;
    }
    SecIdentityRef identity = (SecIdentityRef) CFDictionaryGetValue(CFArrayGetValueAtIndex(items, 0),
        kSecImportItemIdentity);
    CFMutableArrayRef chain = CFArrayCreateMutable(NULL, intermediates, &kCFTypeArrayCallBacks);
    for (int32_t at = 0, offset = 0; at < intermediates; offset += lengths[at], at++) {
        CFDataRef der = CFDataCreate(NULL, encoded + offset, lengths[at]);
        SecCertificateRef certificate = SecCertificateCreateWithData(NULL, der);
        CFRelease(der);
        if (certificate != NULL) {
            CFArrayAppendValue(chain, certificate);
            CFRelease(certificate);
        }
    }
    sec_identity_t made = identity != NULL ? sec_identity_create_with_certificates(identity, chain) : NULL;
    CFRelease(chain);
    CFRelease(items);
    if (made == NULL) *status = errSecItemNotFound;
    return made;
}

int32_t jebol_tls_listen(const void *ipv4, int32_t port, const void *pkcs12, int32_t pkcs12_length,
        const void *password, int32_t password_length, int32_t intermediates, const void *lengths,
        const void *encoded) {
    start_once();
    OSStatus status = errSecSuccess;
    sec_identity_t identity = import_identity(pkcs12, pkcs12_length, password, password_length, intermediates,
        lengths, encoded, &status);
    if (identity == NULL) return JEBOL_TLS_UNUSABLE_IDENTITY;
    jebol_tls_slot *slot = calloc(1, sizeof *slot);
    if (slot == NULL) {
        sec_release(identity);
        return -ENOMEM;
    }
    slot->is_listener = 1;
    slot->theirs = -1;
    slot->ours = -1;
    slot->queue = dispatch_queue_create("org.jebol.tls.listening", DISPATCH_QUEUE_SERIAL);
    __block int32_t id = 0;
    dispatch_sync(table, ^{
        id = add_slot(slot);
    });
    if (id < 0) {
        sec_release(identity);
        return id;
    }
    nw_parameters_t parameters = nw_parameters_create_secure_tcp(^(nw_protocol_options_t tls) {
        sec_protocol_options_t options = nw_tls_copy_sec_protocol_options(tls);
        sec_protocol_options_set_min_tls_protocol_version(options, tls_protocol_version_TLSv12);
        sec_protocol_options_set_local_identity(options, identity);
        sec_release(options);
    }, NW_PARAMETERS_DEFAULT_CONFIGURATION);
    nw_parameters_set_reuse_local_address(parameters, true);
    char port_text[8];
    snprintf(port_text, sizeof port_text, "%d", (int) port);
    nw_listener_t listener;
    in_addr_t local_address;
    memcpy(&local_address, ipv4, sizeof local_address);
    if (local_address == htonl(INADDR_ANY)) {
        listener = nw_listener_create_with_port(port_text, parameters);
    } else {
        char address_text[INET_ADDRSTRLEN];
        inet_ntop(AF_INET, ipv4, address_text, sizeof address_text);
        nw_endpoint_t endpoint = nw_endpoint_create_host(address_text, port_text);
        nw_parameters_set_local_endpoint(parameters, endpoint);
        nw_release(endpoint);
        listener = nw_listener_create(parameters);
    }
    nw_release(parameters);
    if (listener == NULL) return -EADDRNOTAVAIL;
    dispatch_semaphore_t settled = dispatch_semaphore_create(0);
    __block int32_t outcome = 0;
    nw_listener_set_queue(listener, slot->queue);
    nw_listener_set_state_changed_handler(listener, ^(nw_listener_state_t state, nw_error_t error) {
        if (outcome != 0) return;
        if (state == nw_listener_state_ready) {
            outcome = 1;
            dispatch_semaphore_signal(settled);
        } else if (state == nw_listener_state_failed || (state == nw_listener_state_waiting && error != NULL)) {
            int32_t code = error != NULL && nw_error_get_error_domain(error) == nw_error_domain_posix
                ? nw_error_get_error_code(error) : EADDRNOTAVAIL;
            outcome = -code;
            dispatch_semaphore_signal(settled);
        }
    });
    nw_listener_set_new_connection_handler(listener, ^(nw_connection_t connection) {
        accept_connection(id, connection);
    });
    nw_listener_start(listener);
    long timed_out = dispatch_semaphore_wait(settled,
        dispatch_time(DISPATCH_TIME_NOW, (int64_t) JEBOL_TLS_LISTEN_WAIT_SECONDS * NSEC_PER_SEC));
    dispatch_release(settled);
    if (timed_out != 0 || outcome != 1) {
        nw_listener_cancel(listener);
        nw_release(listener);
        return timed_out != 0 ? -ETIMEDOUT : outcome;
    }
    slot->listener = listener;
    return id;
}

int32_t jebol_tls_listener_port(int32_t id) {
    __block int32_t port = 0;
    dispatch_sync(table, ^{
        jebol_tls_slot *slot = find_slot(id);
        if (slot != NULL && slot->listener != NULL) port = nw_listener_get_port(slot->listener);
    });
    return port;
}

int32_t jebol_tls_chain_count(int32_t id) {
    __block int32_t count = 0;
    dispatch_sync(table, ^{
        jebol_tls_slot *slot = find_slot(id);
        if (slot != NULL && slot->chain != NULL) count = (int32_t) CFArrayGetCount(slot->chain);
    });
    return count;
}

int32_t jebol_tls_chain_length(int32_t id, int32_t at) {
    __block int32_t length = -1;
    dispatch_sync(table, ^{
        jebol_tls_slot *slot = find_slot(id);
        if (slot != NULL && slot->chain != NULL && at >= 0 && at < CFArrayGetCount(slot->chain)) {
            length = (int32_t) CFDataGetLength(CFArrayGetValueAtIndex(slot->chain, at));
        }
    });
    return length;
}

int32_t jebol_tls_chain_copy(int32_t id, int32_t at, void *out, int32_t capacity) {
    __block int32_t copied = -1;
    dispatch_sync(table, ^{
        jebol_tls_slot *slot = find_slot(id);
        if (slot == NULL || slot->chain == NULL || at < 0 || at >= CFArrayGetCount(slot->chain)) return;
        CFDataRef der = CFArrayGetValueAtIndex(slot->chain, at);
        CFIndex length = CFDataGetLength(der);
        if (length > capacity) return;
        memcpy(out, CFDataGetBytePtr(der), (size_t) length);
        copied = (int32_t) length;
    });
    return copied;
}

void jebol_tls_answer(int32_t id, int32_t trusted) {
    dispatch_sync(table, ^{
        jebol_tls_slot *slot = find_slot(id);
        if (slot == NULL || slot->complete == NULL) return;
        slot->complete(trusted != 0);
        Block_release(slot->complete);
        slot->complete = NULL;
        if (slot->chain != NULL) {
            CFRelease(slot->chain);
            slot->chain = NULL;
        }
    });
}

int32_t jebol_tls_failure_text(int32_t id, void *out, int32_t capacity) {
    __block int32_t length = 0;
    dispatch_sync(table, ^{
        jebol_tls_slot *slot = find_slot(id);
        if (slot == NULL) return;
        size_t written = strnlen(slot->failure, sizeof slot->failure);
        length = (int32_t) (written < (size_t) capacity ? written : (size_t) capacity);
        memcpy(out, slot->failure, (size_t) length);
    });
    return length;
}

static void read_endpoint(nw_endpoint_t endpoint, int32_t *address, int32_t *port) {
    if (endpoint == NULL) return;
    const struct sockaddr *socket_address = nw_endpoint_get_address(endpoint);
    if (socket_address != NULL && socket_address->sa_family == AF_INET) {
        const struct sockaddr_in *four = (const struct sockaddr_in *) (const void *) socket_address;
        *address = (int32_t) ntohl(four->sin_addr.s_addr);
        *port = ntohs(four->sin_port);
    } else if (socket_address != NULL && socket_address->sa_family == AF_INET6) {
        const struct sockaddr_in6 *six = (const struct sockaddr_in6 *) (const void *) socket_address;
        const uint8_t *octets = six->sin6_addr.s6_addr;
        if (IN6_IS_ADDR_V4MAPPED(&six->sin6_addr)) {
            *address = (int32_t) ((uint32_t) octets[12] << 24 | (uint32_t) octets[13] << 16
                | (uint32_t) octets[14] << 8 | octets[15]);
        } else if (IN6_IS_ADDR_LOOPBACK(&six->sin6_addr)) {
            *address = 0x7F000001;
        }
        *port = ntohs(six->sin6_port);
    }
}

int32_t jebol_tls_ends(int32_t id, void *four_numbers) {
    int32_t *ends = four_numbers;
    memset(ends, 0, sizeof(int32_t) * 4);
    __block nw_connection_t connection = NULL;
    dispatch_sync(table, ^{
        jebol_tls_slot *slot = find_slot(id);
        if (slot != NULL && slot->connection != NULL && !slot->closed) {
            connection = slot->connection;
            nw_retain(connection);
        }
    });
    if (connection == NULL) return -1;
    nw_path_t path = nw_connection_copy_current_path(connection);
    if (path != NULL) {
        nw_endpoint_t local = nw_path_copy_effective_local_endpoint(path);
        nw_endpoint_t remote = nw_path_copy_effective_remote_endpoint(path);
        read_endpoint(local, &ends[0], &ends[1]);
        read_endpoint(remote, &ends[2], &ends[3]);
        if (local != NULL) nw_release(local);
        if (remote != NULL) nw_release(remote);
        nw_release(path);
    }
    nw_release(connection);
    return 0;
}

void jebol_tls_close(int32_t id) {
    dispatch_sync(table, ^{
        jebol_tls_slot *slot = find_slot(id);
        if (slot == NULL || slot->closed) return;
        slot->closed = 1;
        if (slot->complete != NULL) {
            slot->complete(false);
            Block_release(slot->complete);
            slot->complete = NULL;
        }
        if (slot->is_listener) {
            if (slot->listener != NULL) nw_listener_cancel(slot->listener);
        } else if (!slot->ready && slot->connection != NULL) {
            nw_connection_cancel(slot->connection);
        }
    });
}

int32_t jebol_tls_system_trusts(int32_t count, const void *lengths, const void *encoded) {
    const int32_t *each = lengths;
    const uint8_t *bytes = encoded;
    CFMutableArrayRef certificates = CFArrayCreateMutable(NULL, count, &kCFTypeArrayCallBacks);
    for (int32_t at = 0, offset = 0; at < count; offset += each[at], at++) {
        CFDataRef der = CFDataCreate(NULL, bytes + offset, each[at]);
        SecCertificateRef certificate = SecCertificateCreateWithData(NULL, der);
        CFRelease(der);
        if (certificate == NULL) {
            CFRelease(certificates);
            return 0;
        }
        CFArrayAppendValue(certificates, certificate);
        CFRelease(certificate);
    }
    SecPolicyRef policy = SecPolicyCreateBasicX509();
    SecTrustRef trust = NULL;
    int32_t trusted = 0;
    if (SecTrustCreateWithCertificates(certificates, policy, &trust) == errSecSuccess) {
        trusted = SecTrustEvaluateWithError(trust, NULL) ? 1 : 0;
        CFRelease(trust);
    }
    CFRelease(policy);
    CFRelease(certificates);
    return trusted;
}

#else

#include <errno.h>
#include <string.h>

int32_t jebol_tls_available(void) {
    return 0;
}

int32_t jebol_tls_events_descriptor(void) {
    return -ENOSYS;
}

int32_t jebol_tls_next_event(void *four_numbers) {
    (void) four_numbers;
    return 0;
}

int32_t jebol_tls_connect(const void *ipv4, int32_t port, const void *host, int32_t host_length, void *descriptor) {
    (void) ipv4;
    (void) port;
    (void) host;
    (void) host_length;
    (void) descriptor;
    return -ENOSYS;
}

int32_t jebol_tls_listen(const void *ipv4, int32_t port, const void *pkcs12, int32_t pkcs12_length,
        const void *password, int32_t password_length, int32_t intermediates, const void *lengths,
        const void *encoded) {
    (void) ipv4;
    (void) port;
    (void) pkcs12;
    (void) pkcs12_length;
    (void) password;
    (void) password_length;
    (void) intermediates;
    (void) lengths;
    (void) encoded;
    return -ENOSYS;
}

int32_t jebol_tls_listener_port(int32_t id) {
    (void) id;
    return 0;
}

int32_t jebol_tls_chain_count(int32_t id) {
    (void) id;
    return 0;
}

int32_t jebol_tls_chain_length(int32_t id, int32_t at) {
    (void) id;
    (void) at;
    return -1;
}

int32_t jebol_tls_chain_copy(int32_t id, int32_t at, void *out, int32_t capacity) {
    (void) id;
    (void) at;
    (void) out;
    (void) capacity;
    return -1;
}

void jebol_tls_answer(int32_t id, int32_t trusted) {
    (void) id;
    (void) trusted;
}

int32_t jebol_tls_failure_text(int32_t id, void *out, int32_t capacity) {
    (void) id;
    (void) out;
    (void) capacity;
    return 0;
}

int32_t jebol_tls_ends(int32_t id, void *four_numbers) {
    (void) id;
    memset(four_numbers, 0, sizeof(int32_t) * 4);
    return -1;
}

void jebol_tls_close(int32_t id) {
    (void) id;
}

int32_t jebol_tls_system_trusts(int32_t count, const void *lengths, const void *encoded) {
    (void) count;
    (void) lengths;
    (void) encoded;
    return 0;
}

#endif
