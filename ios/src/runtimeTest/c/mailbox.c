#include "jebol_mailbox.h"
#include <pthread.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>

static void require(int holds, const char *description) {
    if (!holds) {
        fprintf(stderr, "FAILED: %s\n", description);
        exit(1);
    }
}

static pthread_mutex_t waiting_mutex = PTHREAD_MUTEX_INITIALIZER;
static pthread_cond_t waiting_changed = PTHREAD_COND_INITIALIZER;
static int consumer_waited;

int jebol_test_cond_wait(pthread_cond_t *condition, pthread_mutex_t *mutex) {
    pthread_mutex_lock(&waiting_mutex);
    consumer_waited = 1;
    pthread_cond_signal(&waiting_changed);
    pthread_mutex_unlock(&waiting_mutex);
    return pthread_cond_wait(condition, mutex);
}

static void copied_bytes_keep_their_run_and_kind(void) {
    jebol_mailbox *mailbox = jebol_mailbox_create(1024);
    require(mailbox != NULL, "a mailbox is allocated");
    uint8_t bytes[] = {0, 127, 128, 255};
    require(jebol_mailbox_send(mailbox, UINT64_MAX, 42, bytes, sizeof bytes)
        == JEBOL_MESSAGE_ACCEPTED, "all byte values and the full run identifier fit");
    memset(bytes, 0, sizeof bytes);
    jebol_message *message = jebol_mailbox_take(mailbox);
    require(message != NULL, "an accepted message is delivered");
    require(message->run_id == UINT64_MAX && message->kind == 42,
        "the envelope keeps its run identifier and kind");
    uint8_t expected[] = {0, 127, 128, 255};
    require(message->length == sizeof expected
        && memcmp(message->bytes, expected, sizeof expected) == 0,
        "the caller may overwrite its buffer after enqueueing");
    jebol_mailbox_close(mailbox);
    require(memcmp(message->bytes, expected, sizeof expected) == 0,
        "closing a mailbox does not free a message the consumer owns");
    jebol_message_release(message);
    jebol_mailbox_destroy(mailbox);
}

static void empty_messages_and_overflow_are_bounded(void) {
    jebol_mailbox *mailbox = jebol_mailbox_create(1024);
    require(mailbox != NULL, "a bounded mailbox is allocated");
    require(jebol_mailbox_send(mailbox, 1, 1, NULL, 1) == JEBOL_INVALID_MESSAGE,
        "a nonempty message needs a source buffer");
    uint8_t byte = 1;
    require(jebol_mailbox_send(mailbox, 1, 1, &byte, SIZE_MAX) == JEBOL_MAILBOX_FULL,
        "a length cannot overflow the envelope allocation");
    size_t accepted = 0;
    while (jebol_mailbox_send(mailbox, 1, 1, NULL, 0) == JEBOL_MESSAGE_ACCEPTED) {
        require(++accepted <= 1024, "empty messages still consume bounded envelope memory");
    }
    require(accepted > 0, "an empty message is valid");
    jebol_message *message = jebol_mailbox_take(mailbox);
    require(message != NULL && message->length == 0, "an empty message can be taken");
    require(jebol_mailbox_send(mailbox, 1, 1, NULL, 0) == JEBOL_MESSAGE_ACCEPTED,
        "taking a message releases capacity even before the consumer frees it");
    jebol_message_release(message);
    jebol_mailbox_close(mailbox);
    require(jebol_mailbox_try_take(mailbox) == NULL, "closing discards pending messages");
    require(jebol_mailbox_take(mailbox) == NULL, "a take after close returns immediately");
    require(jebol_mailbox_send(mailbox, 1, 1, NULL, 0) == JEBOL_MAILBOX_CLOSED,
        "a closed mailbox refuses new messages");
    jebol_mailbox_close(mailbox);
    jebol_mailbox_destroy(mailbox);
}

static void accepted_messages_are_fifo(void) {
    jebol_mailbox *mailbox = jebol_mailbox_create(1024);
    require(mailbox != NULL, "the ordered mailbox is allocated");
    for (uint32_t index = 0; index < 3; index++) {
        require(jebol_mailbox_send(mailbox, index, index, NULL, 0) == JEBOL_MESSAGE_ACCEPTED,
            "an ordered message is accepted");
    }
    for (uint32_t index = 0; index < 3; index++) {
        jebol_message *message = jebol_mailbox_take(mailbox);
        require(message != NULL && message->run_id == index && message->kind == index,
            "accepted messages are delivered in FIFO order");
        jebol_message_release(message);
    }
    jebol_mailbox_destroy(mailbox);
}

enum { PRODUCERS = 4, MESSAGES_PER_PRODUCER = 1000 };

typedef struct {
    jebol_mailbox *mailbox;
    uint64_t producer;
} producer_input;

static void *send_messages(void *argument) {
    producer_input *input = argument;
    for (uint32_t index = 0; index < MESSAGES_PER_PRODUCER; index++) {
        require(jebol_mailbox_send(input->mailbox, input->producer, index, &index, sizeof index)
            == JEBOL_MESSAGE_ACCEPTED, "a concurrent producer's message is accepted");
    }
    return NULL;
}

static void concurrent_producers_keep_their_order(void) {
    jebol_mailbox *mailbox = jebol_mailbox_create(1024 * 1024);
    require(mailbox != NULL, "the shared mailbox is allocated");
    pthread_t threads[PRODUCERS];
    producer_input inputs[PRODUCERS];
    uint32_t expected[PRODUCERS] = {0};
    for (size_t producer = 0; producer < PRODUCERS; producer++) {
        inputs[producer] = (producer_input) {mailbox, producer};
        require(pthread_create(&threads[producer], NULL, send_messages, &inputs[producer]) == 0,
            "a producer thread starts");
    }
    for (size_t index = 0; index < PRODUCERS * MESSAGES_PER_PRODUCER; index++) {
        jebol_message *message = jebol_mailbox_take(mailbox);
        require(message != NULL && message->run_id < PRODUCERS, "each message identifies its producer");
        uint32_t value = UINT32_MAX;
        require(message->length == sizeof value, "each payload has its original size");
        memcpy(&value, message->bytes, sizeof value);
        require(value == expected[message->run_id] && message->kind == value,
            "each producer's messages arrive once, in order, without corrupted bytes");
        expected[message->run_id]++;
        jebol_message_release(message);
    }
    for (size_t producer = 0; producer < PRODUCERS; producer++) {
        require(pthread_join(threads[producer], NULL) == 0, "a producer thread finishes");
        require(expected[producer] == MESSAGES_PER_PRODUCER, "every accepted message was delivered");
    }
    require(jebol_mailbox_try_take(mailbox) == NULL, "no duplicate message remains");
    jebol_mailbox_destroy(mailbox);
}

static void *take_until_closed(void *argument) {
    require(jebol_mailbox_take(argument) == NULL, "closing releases a waiting consumer without a message");
    return NULL;
}

static void closing_wakes_a_consumer(void) {
    jebol_mailbox *mailbox = jebol_mailbox_create(1024);
    require(mailbox != NULL, "the consumer's mailbox is allocated");
    pthread_mutex_lock(&waiting_mutex);
    consumer_waited = 0;
    pthread_mutex_unlock(&waiting_mutex);
    pthread_t consumer;
    require(pthread_create(&consumer, NULL, take_until_closed, mailbox) == 0, "a consumer thread starts");
    pthread_mutex_lock(&waiting_mutex);
    while (!consumer_waited) pthread_cond_wait(&waiting_changed, &waiting_mutex);
    pthread_mutex_unlock(&waiting_mutex);
    jebol_mailbox_close(mailbox);
    require(pthread_join(consumer, NULL) == 0, "a closed mailbox never leaves a consumer waiting");
    jebol_mailbox_destroy(mailbox);
}

void check_mailbox(void) {
    copied_bytes_keep_their_run_and_kind();
    empty_messages_and_overflow_are_bounded();
    accepted_messages_are_fifo();
    concurrent_producers_keep_their_order();
    closing_wakes_a_consumer();
    puts("Native mailbox checks passed");
}
