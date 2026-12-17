#include "jebol_mailbox.h"
#include <pthread.h>
#include <stdlib.h>
#include <string.h>

typedef struct message_node {
    jebol_message message;
    struct message_node *next;
    uint8_t payload[];
} message_node;

struct jebol_mailbox {
    pthread_mutex_t mutex;
    pthread_cond_t available;
    message_node *first;
    message_node *last;
    size_t queued_bytes;
    size_t byte_limit;
    int closed;
};

jebol_mailbox *jebol_mailbox_create(size_t byte_limit) {
    jebol_mailbox *mailbox = calloc(1, sizeof *mailbox);
    if (mailbox == NULL) return NULL;
    mailbox->byte_limit = byte_limit;
    if (pthread_mutex_init(&mailbox->mutex, NULL) != 0) {
        free(mailbox);
        return NULL;
    }
    if (pthread_cond_init(&mailbox->available, NULL) != 0) {
        pthread_mutex_destroy(&mailbox->mutex);
        free(mailbox);
        return NULL;
    }
    return mailbox;
}

jebol_send_status jebol_mailbox_send(jebol_mailbox *mailbox, uint64_t run_id,
        uint32_t kind, const void *bytes, size_t length) {
    if (length != 0 && bytes == NULL) return JEBOL_INVALID_MESSAGE;
    pthread_mutex_lock(&mailbox->mutex);
    if (mailbox->closed) {
        pthread_mutex_unlock(&mailbox->mutex);
        return JEBOL_MAILBOX_CLOSED;
    }
    size_t remaining = mailbox->byte_limit - mailbox->queued_bytes;
    if (remaining < sizeof(message_node) || length > remaining - sizeof(message_node)) {
        pthread_mutex_unlock(&mailbox->mutex);
        return JEBOL_MAILBOX_FULL;
    }
    size_t cost = sizeof(message_node) + length;
    message_node *node = malloc(cost);
    if (node == NULL) {
        pthread_mutex_unlock(&mailbox->mutex);
        return JEBOL_MESSAGE_NO_MEMORY;
    }
    node->message = (jebol_message) {run_id, kind, length, node->payload};
    node->next = NULL;
    if (length != 0) memcpy(node->payload, bytes, length);
    if (mailbox->last == NULL) {
        mailbox->first = node;
    } else {
        mailbox->last->next = node;
    }
    mailbox->last = node;
    mailbox->queued_bytes += cost;
    pthread_cond_signal(&mailbox->available);
    pthread_mutex_unlock(&mailbox->mutex);
    return JEBOL_MESSAGE_ACCEPTED;
}

static jebol_message *remove_first(jebol_mailbox *mailbox) {
    message_node *node = mailbox->first;
    if (node == NULL) return NULL;
    mailbox->first = node->next;
    if (mailbox->first == NULL) mailbox->last = NULL;
    mailbox->queued_bytes -= sizeof(message_node) + node->message.length;
    return &node->message;
}

jebol_message *jebol_mailbox_take(jebol_mailbox *mailbox) {
    pthread_mutex_lock(&mailbox->mutex);
    while (mailbox->first == NULL && !mailbox->closed) {
        if (pthread_cond_wait(&mailbox->available, &mailbox->mutex) != 0) {
            pthread_mutex_unlock(&mailbox->mutex);
            return NULL;
        }
    }
    jebol_message *message = remove_first(mailbox);
    pthread_mutex_unlock(&mailbox->mutex);
    return message;
}

jebol_message *jebol_mailbox_try_take(jebol_mailbox *mailbox) {
    pthread_mutex_lock(&mailbox->mutex);
    jebol_message *message = remove_first(mailbox);
    pthread_mutex_unlock(&mailbox->mutex);
    return message;
}

void jebol_message_release(jebol_message *message) {
    free(message);
}

void jebol_mailbox_close(jebol_mailbox *mailbox) {
    pthread_mutex_lock(&mailbox->mutex);
    mailbox->closed = 1;
    message_node *node = mailbox->first;
    mailbox->first = NULL;
    mailbox->last = NULL;
    mailbox->queued_bytes = 0;
    while (node != NULL) {
        message_node *next = node->next;
        free(node);
        node = next;
    }
    pthread_cond_broadcast(&mailbox->available);
    pthread_mutex_unlock(&mailbox->mutex);
}

void jebol_mailbox_destroy(jebol_mailbox *mailbox) {
    if (mailbox == NULL) return;
    jebol_mailbox_close(mailbox);
    pthread_cond_destroy(&mailbox->available);
    pthread_mutex_destroy(&mailbox->mutex);
    free(mailbox);
}
