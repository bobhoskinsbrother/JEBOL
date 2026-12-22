#pragma once
#include <arpa/inet.h>
#include <errno.h>
#include <fcntl.h>
#include <netdb.h>
#include <netinet/in.h>
#include <netinet/tcp.h>
#include <poll.h>
#include <stdint.h>
#include <stdlib.h>
#include <string.h>
#include <sys/socket.h>
#include <sys/types.h>
#include <unistd.h>

#if defined(MSG_NOSIGNAL)
#define JEBOL_NET_SEND_FLAGS MSG_NOSIGNAL
#else
#define JEBOL_NET_SEND_FLAGS 0
#endif

static int32_t jebol_net_failure(void) {
    return errno > 0 ? -errno : -1;
}

static int32_t jebol_net_would_block(int32_t problem) {
    return problem == -EAGAIN || problem == -EWOULDBLOCK || problem == -EINPROGRESS || problem == -EINTR;
}

static int32_t jebol_net_prepare(int fd) {
    if (fd < 0) return jebol_net_failure();
    int flags = fcntl(fd, F_GETFL, 0);
    if (flags < 0 || fcntl(fd, F_SETFL, flags | O_NONBLOCK) < 0 || fcntl(fd, F_SETFD, FD_CLOEXEC) < 0) {
        int32_t failed = jebol_net_failure();
        close(fd);
        return failed;
    }
#if defined(SO_NOSIGPIPE)
    int on = 1;
    setsockopt(fd, SOL_SOCKET, SO_NOSIGPIPE, &on, sizeof on);
#endif
    return fd;
}

static void jebol_net_address(struct sockaddr_in *address, const void *ipv4, int32_t port) {
    memset(address, 0, sizeof *address);
    address->sin_family = AF_INET;
    address->sin_port = htons((uint16_t) port);
    if (ipv4 != NULL) memcpy(&address->sin_addr.s_addr, ipv4, 4);
    else address->sin_addr.s_addr = htonl(INADDR_ANY);
}

static int32_t jebol_net_connect(const void *ipv4, int32_t port) {
    int32_t fd = jebol_net_prepare(socket(AF_INET, SOCK_STREAM, 0));
    if (fd < 0) return fd;
    struct sockaddr_in address;
    jebol_net_address(&address, ipv4, port);
    if (connect(fd, (struct sockaddr *) &address, sizeof address) != 0 && errno != EINPROGRESS) {
        int32_t failed = jebol_net_failure();
        close(fd);
        return failed;
    }
    return fd;
}

static int32_t jebol_net_connection_error(int32_t fd) {
    int problem = 0;
    socklen_t length = sizeof problem;
    if (getsockopt(fd, SOL_SOCKET, SO_ERROR, &problem, &length) != 0) return jebol_net_failure();
    return problem > 0 ? -problem : 0;
}

static int32_t jebol_net_listen(const void *ipv4, int32_t port) {
    int32_t fd = jebol_net_prepare(socket(AF_INET, SOCK_STREAM, 0));
    if (fd < 0) return fd;
    int on = 1;
    setsockopt(fd, SOL_SOCKET, SO_REUSEADDR, &on, sizeof on);
    struct sockaddr_in address;
    jebol_net_address(&address, ipv4, port);
    if (bind(fd, (struct sockaddr *) &address, sizeof address) != 0 || listen(fd, 16) != 0) {
        int32_t failed = jebol_net_failure();
        close(fd);
        return failed;
    }
    return fd;
}

static int32_t jebol_net_accept(int32_t fd) {
    return jebol_net_prepare(accept(fd, NULL, NULL));
}

static int32_t jebol_net_bind_datagrams(int32_t port) {
    int32_t fd = jebol_net_prepare(socket(AF_INET, SOCK_DGRAM, 0));
    if (fd < 0) return fd;
    struct sockaddr_in address;
    jebol_net_address(&address, NULL, port);
    if (bind(fd, (struct sockaddr *) &address, sizeof address) != 0) {
        int32_t failed = jebol_net_failure();
        close(fd);
        return failed;
    }
    return fd;
}

static int32_t jebol_net_read(int32_t fd, void *into, int32_t capacity) {
    ssize_t arrived = recv(fd, into, (size_t) capacity, 0);
    return arrived < 0 ? jebol_net_failure() : (int32_t) arrived;
}

static int32_t jebol_net_write(int32_t fd, const void *from, int32_t length) {
    ssize_t sent = send(fd, from, (size_t) length, JEBOL_NET_SEND_FLAGS);
    return sent < 0 ? jebol_net_failure() : (int32_t) sent;
}

static int32_t jebol_net_send_to(int32_t fd, const void *ipv4, int32_t port, const void *from, int32_t length) {
    struct sockaddr_in address;
    jebol_net_address(&address, ipv4, port);
    ssize_t sent = sendto(fd, from, (size_t) length, JEBOL_NET_SEND_FLAGS, (struct sockaddr *) &address, sizeof address);
    return sent < 0 ? jebol_net_failure() : (int32_t) sent;
}

static int32_t jebol_net_close(int32_t fd) {
    return close(fd) == 0 ? 0 : jebol_net_failure();
}

static int32_t jebol_net_poll(const int32_t *fds, const int32_t *wanted, int32_t *happened, int32_t count,
        int32_t milliseconds) {
    struct pollfd watched[count > 0 ? count : 1];
    for (int32_t at = 0; at < count; at++) {
        watched[at].fd = fds[at];
        watched[at].events = (short) wanted[at];
        watched[at].revents = 0;
    }
    int ready = poll(count > 0 ? watched : NULL, (nfds_t) count, milliseconds);
    if (ready < 0) return errno == EINTR ? 0 : jebol_net_failure();
    for (int32_t at = 0; at < count; at++) happened[at] = watched[at].revents;
    return ready;
}

static int32_t jebol_net_poll_flag(int32_t which) {
    switch (which) {
        case 0: return POLLIN;
        case 1: return POLLOUT;
        case 2: return POLLERR;
        case 3: return POLLHUP;
        default: return POLLNVAL;
    }
}

static int32_t jebol_net_ends(int32_t fd, int32_t *ends) {
    struct sockaddr_in local;
    struct sockaddr_in remote;
    socklen_t local_length = sizeof local;
    socklen_t remote_length = sizeof remote;
    memset(&local, 0, sizeof local);
    memset(&remote, 0, sizeof remote);
    if (getsockname(fd, (struct sockaddr *) &local, &local_length) != 0) return jebol_net_failure();
    getpeername(fd, (struct sockaddr *) &remote, &remote_length);
    ends[0] = (int32_t) ntohl(local.sin_addr.s_addr);
    ends[1] = ntohs(local.sin_port);
    ends[2] = (int32_t) ntohl(remote.sin_addr.s_addr);
    ends[3] = ntohs(remote.sin_port);
    return 0;
}

static int32_t jebol_net_receive_from(int32_t fd, void *into, int32_t capacity) {
    ssize_t arrived = recvfrom(fd, into, (size_t) capacity, 0, NULL, NULL);
    return arrived < 0 ? jebol_net_failure() : (int32_t) arrived;
}

static int32_t jebol_net_resolve(const void *name, void *ipv4) {
    struct addrinfo wanted;
    memset(&wanted, 0, sizeof wanted);
    wanted.ai_family = AF_INET;
    wanted.ai_socktype = SOCK_STREAM;
    struct addrinfo *found = NULL;
    if (getaddrinfo((const char *) name, NULL, &wanted, &found) != 0 || found == NULL) return 0;
    memcpy(ipv4, &((struct sockaddr_in *) found->ai_addr)->sin_addr.s_addr, 4);
    freeaddrinfo(found);
    return 1;
}

static int32_t jebol_net_name_address(const void *ipv4, void *name, int32_t capacity) {
    struct sockaddr_in address;
    jebol_net_address(&address, ipv4, 0);
    char found[NI_MAXHOST];
    if (getnameinfo((struct sockaddr *) &address, sizeof address, found, sizeof found, NULL, 0, NI_NAMEREQD) != 0) {
        return 0;
    }
    size_t length = strlen(found);
    if (length > (size_t) capacity) return 0;
    memcpy(name, found, length);
    return (int32_t) length;
}

static int32_t jebol_net_host_name(void *name, int32_t capacity) {
    char found[256];
    if (gethostname(found, sizeof found) != 0) return 0;
    found[sizeof found - 1] = '\0';
    size_t length = strlen(found);
    if (length > (size_t) capacity) return 0;
    memcpy(name, found, length);
    return (int32_t) length;
}

static int32_t jebol_net_error_text(int32_t problem, void *text, int32_t capacity) {
    const char *said = strerror(problem < 0 ? -problem : problem);
    size_t length = strlen(said);
    if (length > (size_t) capacity) length = (size_t) capacity;
    memcpy(text, said, length);
    return (int32_t) length;
}
