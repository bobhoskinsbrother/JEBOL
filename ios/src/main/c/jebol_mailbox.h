#pragma once

#include <stddef.h>
#include <stdint.h>

typedef struct jebol_mailbox jebol_mailbox;

typedef struct {
    uint64_t run_id;
    uint32_t kind;
    size_t length;
    const uint8_t *bytes;
} jebol_message;

typedef enum {
    JEBOL_MESSAGE_ACCEPTED,
    JEBOL_MAILBOX_CLOSED,
    JEBOL_MAILBOX_FULL,
    JEBOL_INVALID_MESSAGE,
    JEBOL_MESSAGE_NO_MEMORY
} jebol_send_status;

jebol_mailbox *jebol_mailbox_create(size_t byte_limit);
jebol_send_status jebol_mailbox_send(jebol_mailbox *mailbox, uint64_t run_id,
    uint32_t kind, const void *bytes, size_t length);
jebol_message *jebol_mailbox_take(jebol_mailbox *mailbox);
jebol_message *jebol_mailbox_try_take(jebol_mailbox *mailbox);
void jebol_message_release(jebol_message *message);
void jebol_mailbox_close(jebol_mailbox *mailbox);
void jebol_mailbox_destroy(jebol_mailbox *mailbox);
