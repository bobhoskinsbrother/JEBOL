#include "jebol_engine.h"
#include "drawing-expected.h"
#include <errno.h>
#include <fcntl.h>
#include <pthread.h>
#include <stdarg.h>
#include <stdio.h>
#include <stdlib.h>
#include <stdatomic.h>
#include <string.h>
#include <sys/resource.h>
#include <sys/utsname.h>
#include <time.h>
#include <unistd.h>
#if defined(__APPLE__)
#include <TargetConditionals.h>
#endif

enum { RUNS = 40, TEXT_CAPACITY = 4096 };

typedef struct {
    pthread_mutex_t mutex;
    pthread_cond_t changed;
    pthread_t caller;
    pthread_t runtime;
    int ready;
    int stopped;
    int memory_warning;
    unsigned observed_collections;
    uint64_t blocked_run;
    jebol_bridge_kind blocked_kind;
    int release_callback;
    int firings_handled;
    char asked[TEXT_CAPACITY];
    int sequence;
    int finished_at[RUNS];
    int result_at[RUNS];
    int drawings[RUNS];
    uint8_t *drawing[RUNS];
    size_t drawing_length[RUNS];
    char output[RUNS][TEXT_CAPACITY];
    char result[RUNS][TEXT_CAPACITY];
    char conclusion[RUNS][TEXT_CAPACITY];
    char typing[RUNS][TEXT_CAPACITY];
} observations;

static atomic_uint full_collections;

extern void jebol_test_collect_full(void);

void teavm_gc_collectFull(void) {
    jebol_test_collect_full();
    atomic_fetch_add_explicit(&full_collections, 1, memory_order_release);
}

static void require(int holds, const char *description) {
    if (!holds) {
        fprintf(stderr, "FAILED: %s\n", description);
        exit(1);
    }
}

static void copy_text(char *target, const uint8_t *bytes, size_t length) {
    require(length < TEXT_CAPACITY, "the test's output fits its buffer");
    if (length != 0) memcpy(target, bytes, length);
    target[length] = '\0';
}

static void require_text(const char *actual, const char *expected, const char *description) {
    if (strcmp(actual, expected) != 0) {
        fprintf(stderr, "Expected: %s\nActual:   %s\n", expected, actual);
        require(0, description);
    }
}

static void receive(void *context, uint64_t run, jebol_bridge_kind kind,
        const uint8_t *bytes, size_t length) {
    observations *seen = context;
    pthread_mutex_lock(&seen->mutex);
    require(!pthread_equal(pthread_self(), seen->caller), "the caller never enters TeaVM");
    if (kind == JEBOL_BRIDGE_READY) {
        seen->runtime = pthread_self();
        seen->ready = 1;
    } else {
        require(seen->ready && pthread_equal(pthread_self(), seen->runtime),
            "every native callback comes from the same runtime thread");
    }
    require(run < RUNS, "each callback keeps its run identifier");
    if (kind == JEBOL_BRIDGE_OUTPUT) {
        size_t used = strlen(seen->output[run]);
        require(used + length < TEXT_CAPACITY, "the printed output fits");
        copy_text(seen->output[run] + used, bytes, length);
    } else if (kind == JEBOL_BRIDGE_RESULT || kind == JEBOL_BRIDGE_ERROR) {
        copy_text(seen->result[run], bytes, length);
        seen->result_at[run] = ++seen->sequence;
    } else if (kind == JEBOL_BRIDGE_FINISHED) {
        require(seen->conclusion[run][0] == '\0', "a run finishes exactly once");
        copy_text(seen->conclusion[run], bytes, length);
        seen->finished_at[run] = ++seen->sequence;
    } else if (kind == JEBOL_BRIDGE_EVENT) {
        require(atomic_load_explicit(&full_collections, memory_order_acquire) > seen->observed_collections,
            "a memory warning really completes a full collection before acknowledging it");
        seen->memory_warning++;
    } else if (kind == JEBOL_BRIDGE_DRAW) {
        free(seen->drawing[run]);
        seen->drawing[run] = malloc(length == 0 ? 1 : length);
        require(seen->drawing[run] != NULL, "the test can keep the picture");
        if (length != 0) memcpy(seen->drawing[run], bytes, length);
        seen->drawing_length[run] = length;
        seen->drawings[run]++;
    } else if (kind == JEBOL_BRIDGE_TYPING) {
        copy_text(seen->typing[run], bytes, length);
    } else if (kind == JEBOL_BRIDGE_STOPPED) {
        seen->stopped = 1;
    } else if (kind == JEBOL_BRIDGE_FIRINGS_HANDLED) {
        seen->firings_handled++;
    }
    seen->observed_collections = atomic_load_explicit(&full_collections, memory_order_acquire);
    pthread_cond_broadcast(&seen->changed);
    if (kind == seen->blocked_kind && run == seen->blocked_run) {
        while (!seen->release_callback) pthread_cond_wait(&seen->changed, &seen->mutex);
    }
    pthread_mutex_unlock(&seen->mutex);
}

static void await_ready(observations *seen) {
    pthread_mutex_lock(&seen->mutex);
    while (!seen->ready) pthread_cond_wait(&seen->changed, &seen->mutex);
    pthread_mutex_unlock(&seen->mutex);
}

static void await_finished(observations *seen, uint64_t run) {
    pthread_mutex_lock(&seen->mutex);
    struct timespec deadline;
    clock_gettime(CLOCK_REALTIME, &deadline);
    deadline.tv_sec += 30;
    while (seen->conclusion[run][0] == '\0') {
        if (pthread_cond_timedwait(&seen->changed, &seen->mutex, &deadline) == ETIMEDOUT) {
            fprintf(stderr, "Run %llu never finished\nIt printed: %s\nIts result: %s\n",
                (unsigned long long) run, seen->output[run], seen->result[run]);
            require(0, "the run finishes");
        }
    }
    pthread_mutex_unlock(&seen->mutex);
}

static void await_printed(observations *seen, uint64_t run, const char *text) {
    pthread_mutex_lock(&seen->mutex);
    struct timespec deadline;
    clock_gettime(CLOCK_REALTIME, &deadline);
    deadline.tv_sec += 30;
    while (strstr(seen->output[run], text) == NULL) {
        if (pthread_cond_timedwait(&seen->changed, &seen->mutex, &deadline) == ETIMEDOUT) {
            fprintf(stderr, "Run %llu never printed: %s\nIt printed: %s\nIts result: %s\n",
                (unsigned long long) run, text, seen->output[run], seen->result[run]);
            require(0, "the run prints what it was expected to");
        }
    }
    pthread_mutex_unlock(&seen->mutex);
}

static void await_memory_warning(observations *seen, int count) {
    pthread_mutex_lock(&seen->mutex);
    while (seen->memory_warning < count) pthread_cond_wait(&seen->changed, &seen->mutex);
    pthread_mutex_unlock(&seen->mutex);
}

static void block_callback(observations *seen, uint64_t run, jebol_bridge_kind kind) {
    pthread_mutex_lock(&seen->mutex);
    seen->blocked_run = run;
    seen->blocked_kind = kind;
    seen->release_callback = 0;
    pthread_mutex_unlock(&seen->mutex);
}

static void release_callback(observations *seen) {
    pthread_mutex_lock(&seen->mutex);
    seen->release_callback = 1;
    pthread_cond_broadcast(&seen->changed);
    pthread_mutex_unlock(&seen->mutex);
}

static const char *expected_platform(void) {
#if TARGET_OS_IOS
    return "iOS";
#else
    static struct utsname named;
    uname(&named);
    return named.sysname;
#endif
}

static void submit(uint64_t run, const char *source) {
    require(jebol_engine_submit(run, source, strlen(source)), "the script is accepted");
}

static int32_t decode_stand_in(void *context, const uint8_t *encoded, size_t length, int32_t frame,
        int32_t *wide, int32_t *high, uint8_t **rgba) {
    observations *seen = context;
    require(pthread_equal(pthread_self(), seen->runtime), "decoding is asked on the runtime thread");
    if (length != 2 || encoded[0] != 1 || encoded[1] != 2 || frame != 1) return 0;
    static const uint8_t pixels[] = {1, 2, 3, 4, 5, 6, 7, 8};
    *rgba = malloc(sizeof pixels);
    memcpy(*rgba, pixels, sizeof pixels);
    *wide = 2;
    *high = 1;
    return 1;
}

static int32_t encode_stand_in(void *context, const uint8_t *rgba, int32_t wide, int32_t high,
        const char *type, uint8_t **encoded, size_t *length) {
    observations *seen = context;
    require(pthread_equal(pthread_self(), seen->runtime), "encoding is asked on the runtime thread");
    if (strcmp(type, "jpeg") != 0) return 0;
    char described[64];
    int written = snprintf(described, sizeof described, "%s %dx%d %d.%d.%d.%d",
        type, wide, high, rgba[0], rgba[1], rgba[2], rgba[3]);
    *encoded = malloc((size_t) written);
    memcpy(*encoded, described, (size_t) written);
    *length = (size_t) written;
    return 1;
}

static int32_t convert_stand_in(void *context, const uint8_t *name, size_t length, uint8_t *ascii, size_t capacity) {
    (void) context;
    const char *known = "b\xc3\xbc" "cher.de";
    const char *converted = "xn--bcher-kva.de";
    if (length != strlen(known) || memcmp(name, known, length) != 0 || capacity < strlen(converted)) return -1;
    memcpy(ascii, converted, strlen(converted));
    return (int32_t) strlen(converted);
}

static void record_asked(observations *seen, const char *format, ...) {
    require(pthread_equal(pthread_self(), seen->runtime), "the scheduler is asked on the runtime thread");
    pthread_mutex_lock(&seen->mutex);
    size_t used = strlen(seen->asked);
    va_list arguments;
    va_start(arguments, format);
    int written = vsnprintf(seen->asked + used, TEXT_CAPACITY - used, format, arguments);
    va_end(arguments);
    require(written > 0 && used + (size_t) written < TEXT_CAPACITY, "what the scheduler was asked fits");
    pthread_cond_broadcast(&seen->changed);
    pthread_mutex_unlock(&seen->mutex);
}

static long minutes_ahead(const int32_t *moment) {
    struct tm local = {
        .tm_year = moment[0] - 1900, .tm_mon = moment[1] - 1, .tm_mday = moment[2],
        .tm_hour = moment[3], .tm_min = moment[4], .tm_sec = moment[5], .tm_isdst = -1
    };
    return (long) ((difftime(mktime(&local), time(NULL)) + 30) / 60);
}

static void wake_at_stand_in(void *context, const int32_t *moment) {
    record_asked(context, "wake in %ld; ", minutes_ahead(moment));
}

static void stop_waking_stand_in(void *context) {
    record_asked(context, "stop waking; ");
}

static void notify_stand_in(void *context, const uint8_t *name, size_t length, const int32_t *moment,
        int32_t repeat) {
    record_asked(context, "notify %.*s in %ld repeat %d; ", (int) length, (const char *) name,
        minutes_ahead(moment), repeat);
}

static void cancel_notification_stand_in(void *context, const uint8_t *name, size_t length) {
    record_asked(context, "cancel %.*s; ", (int) length, (const char *) name);
}

static int32_t keep_running_stand_in(void *context, const uint8_t *purpose, size_t length) {
    record_asked(context, "keep running %.*s; ", (int) length, (const char *) purpose);
    return 1;
}

static void stop_keeping_running_stand_in(void *context) {
    record_asked(context, "stop keeping running; ");
}

static const jebol_wake_scheduler scheduler_stand_in = {
    .wake_at = wake_at_stand_in,
    .stop_waking = stop_waking_stand_in,
    .schedule_notification = notify_stand_in,
    .cancel_notification = cancel_notification_stand_in,
    .keep_running = keep_running_stand_in,
    .stop_keeping_running = stop_keeping_running_stand_in
};

static void await_firings_handled(observations *seen, int count) {
    pthread_mutex_lock(&seen->mutex);
    struct timespec deadline;
    clock_gettime(CLOCK_REALTIME, &deadline);
    deadline.tv_sec += 30;
    while (seen->firings_handled < count) {
        if (pthread_cond_timedwait(&seen->changed, &seen->mutex, &deadline) == ETIMEDOUT) {
            require(0, "the firing is handled");
        }
    }
    pthread_mutex_unlock(&seen->mutex);
}

static void require_asked(observations *seen, uint64_t run, const char *expected, const char *description) {
    if (strcmp(seen->asked, expected) != 0) {
        fprintf(stderr, "Run %llu printed: %s\nIts result: %s\n", (unsigned long long) run,
            seen->output[run], seen->result[run]);
    }
    require_text(seen->asked, expected, description);
}

static void clear_asked(observations *seen) {
    pthread_mutex_lock(&seen->mutex);
    seen->asked[0] = '\0';
    pthread_mutex_unlock(&seen->mutex);
}

static char offscreen_drawing[TEXT_CAPACITY];
static int32_t offscreen_size[2];

static int32_t paint_offscreen(void *context, const uint8_t *drawing, size_t length,
        int32_t wide, int32_t high, uint8_t *rgba) {
    observations *seen = context;
    require(pthread_equal(pthread_self(), seen->runtime), "offscreen painting is asked on the runtime thread");
    copy_text(offscreen_drawing, drawing, length);
    offscreen_size[0] = wide;
    offscreen_size[1] = high;
    for (int32_t at = 0; at < wide * high; at++) {
        rgba[at * 4] = 10;
        rgba[at * 4 + 1] = (uint8_t) at;
        rgba[at * 4 + 2] = 30;
        rgba[at * 4 + 3] = 255;
    }
    return 1;
}

static int input(uint64_t run, const char *line) {
    return jebol_engine_input(run, line, strlen(line));
}

static void show_around(const char *label, const uint8_t *bytes, size_t length, size_t at) {
    size_t from = at > 120 ? at - 120 : 0;
    size_t to = at + 120 < length ? at + 120 : length;
    fprintf(stderr, "%s, bytes %zu to %zu of %zu:\n%.*s\n", label, from, to, length,
        (int) (to - from), (const char *) bytes + from);
}

static void require_same_drawing(const uint8_t *actual, size_t length) {
    size_t expected = sizeof jebol_drawing_expected;
    size_t shorter = length < expected ? length : expected;
    size_t at = 0;
    while (at < shorter && actual[at] == jebol_drawing_expected[at]) at++;
    if (at == shorter && length == expected) return;
    fprintf(stderr, "The native picture first differs from the JVM's at byte %zu\n", at);
    show_around("JVM", jebol_drawing_expected, expected, at);
    show_around("Native", actual, length, at);
    require(0, "the native picture is byte for byte the JVM's");
}

static int descriptors_open(void) {
    struct rlimit limit;
    require(getrlimit(RLIMIT_NOFILE, &limit) == 0, "the file descriptor limit is available");
    rlim_t maximum = limit.rlim_cur < 4096 ? limit.rlim_cur : 4096;
    int count = 0;
    for (int descriptor = 0; descriptor < (int) maximum; descriptor++) {
        if (fcntl(descriptor, F_GETFD) != -1) count++;
    }
    return count;
}

int main(int argc, char **argv) {
    require(argc == 2, "the test has a filesystem root");
    const int64_t mib = INT64_C(1024) * 1024;
    require(jebol_choose_heap_limit(64 * mib, 0) == 0, "startup refuses insufficient host memory");
    require(jebol_choose_heap_limit(128 * mib, 0) == 64 * mib, "startup reserves memory for the host");
    require(jebol_choose_heap_limit(INT64_MAX, 0) < 2048 * mib, "the native heap size cannot overflow TeaVM");
    require(jebol_choose_heap_limit(512 * mib, 96 * mib) == 96 * mib, "an explicit smaller heap is respected");
    require(!jebol_engine_submit(1, "1 + 2", 5), "a script cannot run before startup");
    observations seen = {
        .mutex = PTHREAD_MUTEX_INITIALIZER,
        .changed = PTHREAD_COND_INITIALIZER,
        .caller = pthread_self()
    };
    jebol_engine_status startup = jebol_engine_start(argv[1], 128 * mib, 1024 * 1024, receive, &seen);
    if (startup != JEBOL_ENGINE_STARTED) fprintf(stderr, "Runtime startup returned %d\n", startup);
    require(startup == JEBOL_ENGINE_STARTED, "the runtime starts on its own thread");
    require(jebol_engine_start(argv[1], 128 * mib, 1024 * 1024, receive, &seen)
        == JEBOL_ENGINE_ALREADY_STARTED, "a second thread cannot initialize TeaVM again");
    await_ready(&seen);
    extern int64_t teavm_gc_maxAvailableBytes;
    require(teavm_gc_maxAvailableBytes == jebol_engine_heap_limit()
        && teavm_gc_maxAvailableBytes <= 128 * mib, "the chosen heap limit reaches TeaVM's allocator");
    require(jebol_bridge_print("wrong thread", 12) < 0, "the caller cannot publish as the interpreter thread");
    require(jebol_engine_memory_warning(), "a memory warning wakes an idle runtime");
    await_memory_warning(&seen, 1);
    char source[] = "1 + 2";
    require(jebol_engine_submit(1, source, strlen(source)), "a first script is accepted");
    memset(source, '0', strlen(source));
    await_finished(&seen, 1);
    require(strcmp(seen.result[1], "3") == 0, "the runtime evaluates its own copy of the script");
    int before = descriptors_open();
    submit(2, "secret: 99 write %kept.txt {kept} p: open/write %held.txt write p {partial} print {busy} forever []");
    await_printed(&seen, 2, "busy");
    require(jebol_engine_memory_warning(), "a memory warning reaches a computing script");
    await_memory_warning(&seen, 2);
    require(jebol_engine_stop(2), "a computing script can be stopped from C");
    await_finished(&seen, 2);
    require(strcmp(seen.conclusion[2], "CANCELLED") == 0, "a computing run reports cancellation");
    require(descriptors_open() == before, "a stopped run closes the files it held");
    submit(3, "reduce [value? 'secret read/string %kept.txt read/string %held.txt]");
    await_finished(&seen, 3);
    require_text(seen.result[3], "[#(false) \"kept\" \"partial\"]",
        "the new interpreter forgets variables but keeps completed and partial file writes");
    submit(4, "print {waiting} wait 60 42");
    await_printed(&seen, 4, "waiting");
    require(jebol_engine_post(4, JEBOL_EVENT_MEMORY_WARNING, NULL, 0), "a memory warning is queued as bytes");
    await_memory_warning(&seen, 3);
    require(jebol_engine_post(4, JEBOL_EVENT_ESCAPE, NULL, 0), "an escape reaches a paused interpreter");
    await_finished(&seen, 4);
    require(strcmp(seen.conclusion[4], "HALTED") == 0, "an escape ends a wait without another Java thread");
    submit(5, "print {second-wait} wait 60 42");
    await_printed(&seen, 5, "second-wait");
    require(!jebol_engine_post(4, JEBOL_EVENT_ESCAPE, NULL, 0), "a stale event cannot reach the next run");
    require(jebol_engine_stop(5), "the next run is still running after the stale escape");
    await_finished(&seen, 5);
    require(strcmp(seen.conclusion[5], "CANCELLED") == 0, "the stale escape was not delivered");
    submit(6, "length? {🙂}");
    await_finished(&seen, 6);
    require(strcmp(seen.result[6], "1") == 0, "four-byte UTF-8 arrives through the byte bridge, not arguments");
    submit(7, "1 + 2");
    await_finished(&seen, 7);
    require(strcmp(seen.result[7], "3") == 0, "a fresh interpreter still runs after cancellation and escape");
    require(!jebol_engine_submit(7, "99", 2), "a run identifier cannot be reused");
    require(!jebol_engine_stop(7), "a finished run cannot be stopped again");
    block_callback(&seen, 8, JEBOL_BRIDGE_OUTPUT);
    submit(8, "secret: 100 p: open/write %superseded.txt print {superseded} forever []");
    await_printed(&seen, 8, "superseded");
    submit(9, "write %must-not-run.txt {wrong}");
    submit(10, "value? 'secret");
    release_callback(&seen);
    await_finished(&seen, 10);
    require(strcmp(seen.conclusion[8], "CANCELLED") == 0, "a new submission stops the active job");
    require(strcmp(seen.conclusion[9], "CANCELLED") == 0 && seen.result[9][0] == '\0',
        "a superseded pending job never enters an interpreter");
    require(strcmp(seen.result[10], "#(false)") == 0 && seen.finished_at[8] < seen.finished_at[9]
        && seen.finished_at[9] < seen.result_at[10], "the unfinished jobs are reported before the fresh run starts");
    require(descriptors_open() == before, "a superseded job closes its held files");
    submit(11, "exists? %must-not-run.txt");
    await_finished(&seen, 11);
    require_text(seen.result[11], "_", "the discarded pending script has no effects");
    block_callback(&seen, 12, JEBOL_BRIDGE_OUTPUT);
    submit(12, "print {pending-stop} forever []");
    await_printed(&seen, 12, "pending-stop");
    submit(13, "99");
    require(jebol_engine_stop(13) && jebol_engine_stop(12), "both a pending and an active script can be stopped");
    release_callback(&seen);
    await_finished(&seen, 13);
    require_text(seen.conclusion[13], "CANCELLED", "stopping the old run cannot undo cancellation of the pending run");
    require(seen.result[13][0] == '\0', "a stopped pending script never evaluates");
    block_callback(&seen, 14, JEBOL_BRIDGE_RESULT);
    submit(14, "1 + 2");
    pthread_mutex_lock(&seen.mutex);
    while (seen.result[14][0] == '\0') pthread_cond_wait(&seen.changed, &seen.mutex);
    pthread_mutex_unlock(&seen.mutex);
    require(jebol_engine_stop(14), "the host can stop a run until its completion is published");
    release_callback(&seen);
    await_finished(&seen, 14);
    require_text(seen.conclusion[14], "CANCELLED", "a stop accepted just before completion still reports cancellation");
    submit(15, "view/no-wait make gob! [size: 10x10 color: 1.2.3] 1");
    await_finished(&seen, 15);
    require(seen.drawings[15] == 0, "nothing is painted before the host has reported a view");
    require(!jebol_engine_viewport(0, 240) && !jebol_engine_viewport(320, -1),
        "an empty or negative view is refused");
    require(jebol_engine_viewport(jebol_drawing_wide, jebol_drawing_high), "the view's size is accepted");
    require(jebol_engine_submit(16, jebol_drawing_script, sizeof jebol_drawing_script),
        "the drawing script is accepted");
    await_finished(&seen, 16);
    require(seen.drawings[16] > 0, "showing a gob in a reported view sends a picture");
    require_same_drawing(seen.drawing[16], seen.drawing_length[16]);
    submit(17, "big: make image! 600x600 g: make gob! [size: 600x600] g/draw: compose [image (big) 0x0] "
        "view/no-wait g 1");
    await_finished(&seen, 17);
    require(seen.drawings[17] == 0 && strcmp(seen.conclusion[17], "PRODUCED_VALUE") != 0,
        "a picture larger than the mailbox is refused rather than claimed painted");
    require(strstr(seen.result[17], "more than the native bridge carries") != NULL,
        "the refused picture says why");
    submit(18, "print {after}");
    await_finished(&seen, 18);
    require(seen.drawings[18] == 0, "a picture belongs to the run that painted it");
    require(!input(18, "pointer down 1 0 5 5 1 0 0"), "input for a finished run is refused");
    submit(19, "window: view/no-wait make gob! [size: 200x100 color: 200.40.40] window/offset: 0x0 "
        "show system/view/screen-gob "
        "handle-events [name: 'heard priority: 100 handler: func [event] ["
        "if event/type = 'up [print rejoin [{up-at } event/offset {;}]] "
        "if event/type = 'key [print rejoin [{key } to integer! event/key {;}]] "
        "if event/type = 'control [print rejoin [{control } event/key {;}]] "
        "none]] print {listening} do-events");
    await_printed(&seen, 19, "listening");
    require(!input(19, ""), "empty input is refused");
    char too_long[5000];
    memset(too_long, 'a', sizeof too_long - 1);
    too_long[sizeof too_long - 1] = '\0';
    require(!input(19, too_long), "input longer than the bridge carries is refused");
    require(input(19, "pointer down 1 1000 15 25 1 0 0") && input(19, "pointer up 1 1040 15 25 1 0 0"),
        "a tap is accepted for the running script");
    await_printed(&seen, 19, "up-at 15x25;");
    require(input(19, "typed é\n"), "typed text is accepted");
    await_printed(&seen, 19, "key 233;\nkey 13;");
    require(input(19, "key left") && input(19, "key backspace"), "named keys are accepted");
    await_printed(&seen, 19, "control left;\nkey 8;");
    require(input(19, "nonsense 1 2 3"), "input the bridge cannot read is still carried to the runtime");
    require(input(19, "key page-down"), "input after an unreadable line still arrives");
    await_printed(&seen, 19, "control page-down;");
    require(jebol_engine_stop(19), "the listening script can be stopped");
    await_finished(&seen, 19);
    require(!input(19, "key left"), "input for a stopped run is refused");
    require(seen.typing[19][0] == '\0', "a script that never asks for typing does not take the keyboard");
    submit(20, "view/no-wait make gob! [size: 100x100] show-soft-keyboard print {asked} 1");
    await_finished(&seen, 20);
    require_text(seen.typing[20], "take", "a script that asks for the keyboard tells the host to take typing");
    submit(21, "view/no-wait make gob! [size: 100x100] "
        "handle-events [name: 'moves priority: 100 handler: func [event] ["
        "if find [back forward] event/type [print rejoin [{arrived } event/type { } mold current-place {;}]] "
        "if find [minimize restore] event/type [print rejoin [form event/type {;}]] "
        "none]] go 'second print {at-second} do-events");
    await_printed(&seen, 21, "at-second");
    require(input(21, "navigate back"), "a swipe back is accepted");
    await_printed(&seen, 21, "arrived back [];");
    require(input(21, "navigate forward"), "a swipe forward is accepted");
    await_printed(&seen, 21, "arrived forward [second];");
    require(input(21, "visible 0"), "leaving the app is accepted");
    await_printed(&seen, 21, "minimize;");
    require(input(21, "visible 1"), "returning to the app is accepted");
    await_printed(&seen, 21, "minimize;\nrestore;");
    require(jebol_engine_stop(21), "the script with places can be stopped");
    await_finished(&seen, 21);
    const char *pictured = "img: to image! make gob! [size: 3x2 color: 1.2.3] reduce [img/size img/1 img/2 img/6]";
    submit(22, pictured);
    await_finished(&seen, 22);
    require(strstr(seen.result[22], "error") != NULL || strcmp(seen.conclusion[22], "PRODUCED_VALUE") != 0,
        "a gob cannot become an image before the host can paint one");
    jebol_engine_paint_offscreen_with(paint_offscreen, &seen);
    submit(23, pictured);
    await_finished(&seen, 23);
    require_text(seen.result[23], "[3x2 10.0.30.255 10.1.30.255 10.5.30.255]",
        "a gob becomes the image the host painted, pixel by pixel in order");
    require(offscreen_size[0] == 3 && offscreen_size[1] == 2, "the host is asked for the gob's size");
    require(strstr(offscreen_drawing, "\"type\":\"fill\"") != NULL && strstr(offscreen_drawing, "#010203") != NULL,
        "the host is given the gob's drawing message");
    submit(24, "reduce [form system/platform access-os 'pid]");
    await_finished(&seen, 24);
    char machine[TEXT_CAPACITY];
    snprintf(machine, sizeof machine, "[\"%s\" %d]", expected_platform(), (int) getpid());
    require_text(seen.result[24], machine, "the platform is iOS's own name, and the process number is the app's");
    submit(25, "e: try [image/load/as #{0102} 'png] e/id");
    await_finished(&seen, 25);
    require_text(seen.result[25], "feature-na", "images are refused before the host gives a codec");
    jebol_engine_code_images_with(decode_stand_in, encode_stand_in, &seen);
    submit(26, "i: image/load/as #{0102} 'png reduce [i/size i/1 i/2 "
        "(e: try [image/load/frame/as #{0102} 2 'png] e/id) (e: try [image/load/as #{0102} 'ico] e/id)]");
    await_finished(&seen, 26);
    require_text(seen.result[26], "[2x1 1.2.3.4 5.6.7.8 no-codec bad-func-arg]",
        "the host's codec decodes, a frame it has not got is no-codec, a type it has not got is bad-func-arg");
    submit(27, "i: make image! [2x1 9.8.7] reduce [to string! image/save/as none i 'jpeg "
        "copy/part image/save/as none i 'bmp 2 (e: try [image/save/as none i 'tiff] e/id)]");
    await_finished(&seen, 27);
    require_text(seen.result[27], "[\"jpeg 2x1 9.8.7.255\" #{424D} no-codec]",
        "the host's codec encodes, bitmaps are the core's own, and a refused encoding is no-codec");
    const char *host_names = "reduce [ascii-host {b\xc3\xbc" "cher.de} ascii-host {plain.de} ascii-host {n\xc3\xb6pe.de}]";
    submit(28, host_names);
    await_finished(&seen, 28);
    require_text(seen.result[28], "[\"b\xc3\xbc" "cher.de\" \"plain.de\" \"n\xc3\xb6pe.de\"]",
        "with no converter a host name that is not ASCII is left as written");
    jebol_engine_convert_host_names_with(convert_stand_in, NULL);
    submit(29, host_names);
    await_finished(&seen, 29);
    require_text(seen.result[29], "[\"xn--bcher-kva.de\" \"plain.de\" \"n\xc3\xb6pe.de\"]",
        "the host's converter turns a host name into ASCII, and one it refuses is left as written");
    submit(30, "e: try [alarm 'wake [in 1 minutes] %wake.reb] reduce [e/id make-dir/deep %deep/er/ exists? %deep/er/]");
    await_finished(&seen, 30);
    require_text(seen.result[30], "[no-service %deep/er/ dir]",
        "with no wake scheduler the background answers no-service, and a folder is made with its parents");
    jebol_engine_schedule_wakes_with(&scheduler_stand_in, &seen);
    submit(31, "write %wake.reb {write %woke.txt {woke}} "
        "alarm 'wake [in 1 minutes] %wake.reb scheduled-job 'sync [every 15 minutes] %sync.reb "
        "foreground-service {Syncing} foreground-service none");
    await_finished(&seen, 31);
    require_asked(&seen, 31, "cancel wake; notify wake in 1 repeat 0; wake in 15; "
        "keep running Syncing; stop keeping running; ",
        "an alarm is a notification, a job a wake, and a foreground service is asked for by its purpose");
    require(!jebol_engine_fire(JEBOL_FIRING_ALARM, "", 0), "an alarm firing names its alarm");
    require(jebol_engine_fire(JEBOL_FIRING_ALARM, "wake", 4), "an alarm firing is accepted while idle");
    await_firings_handled(&seen, 1);
    submit(32, "reduce [read/string %woke.txt length? scheduled]");
    await_finished(&seen, 32);
    require_text(seen.result[32], "[\"woke\" 1]",
        "with no script running the alarm's script runs on its own, and a one-off alarm leaves the schedule");
    submit(33, "write %ring.reb {write %rang.txt {rang}} alarm 'ring [in 1 minutes] %ring.reb "
        "heard: none system/ports/event/awake: func [event] [heard: event true] "
        "print {listening} wait [system/ports/event 30] reduce [heard/type heard/data attempt [read/string %rang.txt]]");
    await_printed(&seen, 33, "listening");
    require(jebol_engine_fire(JEBOL_FIRING_ALARM, "ring", 4), "an alarm firing is accepted while a script waits");
    await_finished(&seen, 33);
    require_text(seen.result[33], "[alarm ring \"rang\"]",
        "a running script hears the alarm as an event and runs its script itself");
    await_firings_handled(&seen, 2);
    clear_asked(&seen);
    require(jebol_engine_fire(JEBOL_FIRING_WAKE, NULL, 0), "a wake is accepted");
    await_firings_handled(&seen, 3);
    require_asked(&seen, 33, "wake in 15; ", "a wake with no job due fires nothing and asks for the next wake");
    submit(34, "print {shutdown} forever []");
    await_printed(&seen, 34, "shutdown");
    jebol_engine_shutdown();
    require(jebol_engine_join() == 0 && seen.stopped, "shutdown joins the one runtime thread");
    require(strcmp(seen.conclusion[34], "CANCELLED") == 0, "shutdown also stops a computing script");
    require(!jebol_engine_submit(35, "99", 2), "a stopped runtime refuses new work");
    require(!jebol_engine_fire(JEBOL_FIRING_WAKE, NULL, 0), "a stopped runtime refuses a firing");
    require(!jebol_engine_viewport(320, 240), "a stopped runtime refuses a view");
    require(!input(34, "key left"), "a stopped runtime refuses input");
    puts("Native interpreter bridge checks passed");
    return 0;
}
