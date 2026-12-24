#include "jebol_engine.h"
#include "drawing-expected.h"
#include <errno.h>
#include <fcntl.h>
#include <limits.h>
#include <pthread.h>
#include <stdarg.h>
#include <stdio.h>
#include <stdlib.h>
#include <stdatomic.h>
#include <string.h>
#include <sys/resource.h>
#include <sys/stat.h>
#include <sys/utsname.h>
#include <time.h>
#include <unistd.h>
#if defined(__APPLE__)
#include <TargetConditionals.h>
#endif

enum { RUNS = 71, TEXT_CAPACITY = 4096, EDITOR_CAPACITY = 65536 };

typedef struct {
    uint64_t run;
    uint32_t number;
    uint32_t kind;
    char text[TEXT_CAPACITY];
} asked_question;

#define answer(run, number, literal) jebol_engine_answer((run), (number), (literal), sizeof(literal) - 1)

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
    int questions;
    asked_question question;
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
    char place[RUNS][TEXT_CAPACITY];
    char to_editor[EDITOR_CAPACITY];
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

static void write_text(const char *path, const char *text) {
    FILE *file = fopen(path, "w");
    require(file != NULL && fputs(text, file) >= 0 && fclose(file) == 0, "a file is written for the host");
}

static void require_file(const char *path, const char *expected, const char *description) {
    char contents[TEXT_CAPACITY] = {0};
    FILE *file = fopen(path, "r");
    require(file != NULL, description);
    size_t read = fread(contents, 1, sizeof contents - 1, file);
    fclose(file);
    contents[read] = '\0';
    require_text(contents, expected, description);
}

static void write_file_in(const char *folder, const char *name, const char *contents) {
    char path[PATH_MAX + 64];
    snprintf(path, sizeof path, "%s/%s", folder, name);
    FILE *file = fopen(path, "w");
    require(file != NULL, "a carried file is written");
    fputs(contents, file);
    fclose(file);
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
    } else if (kind == JEBOL_BRIDGE_PLACE) {
        copy_text(seen->place[run], bytes, length);
    } else if (kind == JEBOL_BRIDGE_TO_EDITOR) {
        size_t used = strlen(seen->to_editor);
        require(used + length + 2 < EDITOR_CAPACITY, "what the editor is told fits");
        memcpy(seen->to_editor + used, bytes, length);
        seen->to_editor[used + length] = '\n';
        seen->to_editor[used + length + 1] = '\0';
    } else if (kind == JEBOL_BRIDGE_STOPPED) {
        seen->stopped = 1;
    } else if (kind == JEBOL_BRIDGE_FIRINGS_HANDLED) {
        seen->firings_handled++;
    } else if (kind == JEBOL_BRIDGE_QUESTION) {
        require(length >= 8, "a question carries its number and kind");
        seen->question.run = run;
        memcpy(&seen->question.number, bytes, 4);
        memcpy(&seen->question.kind, bytes + 4, 4);
        copy_text(seen->question.text, bytes + 8, length - 8);
        seen->questions++;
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

static asked_question film_until_finished(observations *seen, uint64_t run, int32_t stream, const uint8_t *pixels,
        int asked_before) {
    asked_question stopped = {0};
    int answered = 0;
    struct timespec frame_interval = {0, 40 * 1000000L};
    for (int frames = 0; frames < 750; frames++) {
        pthread_mutex_lock(&seen->mutex);
        int finished = seen->conclusion[run][0] != '\0';
        int asked = seen->questions > asked_before;
        if (asked && !answered) stopped = seen->question;
        pthread_mutex_unlock(&seen->mutex);
        if (finished) return stopped;
        if (asked && !answered) {
            require(answer(run, stopped.number, "\x01"), "the camera is stopped");
            answered = 1;
        }
        jebol_engine_frame(stream, 2, 1, pixels, 8);
        nanosleep(&frame_interval, NULL);
    }
    require(0, "the run that films finishes");
    return stopped;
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

static int32_t notify_stand_in(void *context, const uint8_t *name, size_t length, const int32_t *moment,
        int32_t repeat) {
    record_asked(context, "notify %.*s in %ld repeat %d; ", (int) length, (const char *) name,
        minutes_ahead(moment), repeat);
    return !(length >= 7 && memcmp(name, "refused", 7) == 0);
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
            fprintf(stderr, "Firings handled: %d of %d\n", seen->firings_handled, count);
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

static asked_question await_question(observations *seen, int count) {
    pthread_mutex_lock(&seen->mutex);
    struct timespec deadline;
    clock_gettime(CLOCK_REALTIME, &deadline);
    deadline.tv_sec += 30;
    while (seen->questions < count) {
        if (pthread_cond_timedwait(&seen->changed, &seen->mutex, &deadline) == ETIMEDOUT) {
            fprintf(stderr, "Only %d questions came, not %d; the last, of run %llu, was kind %u: %s\n",
                seen->questions, count, (unsigned long long) seen->question.run, seen->question.kind,
                seen->question.text);
            fprintf(stderr, "That run ended %s: %s\n", seen->conclusion[seen->question.run],
                seen->result[seen->question.run]);
            require(0, "the question is asked");
        }
    }
    asked_question asked = seen->question;
    pthread_mutex_unlock(&seen->mutex);
    return asked;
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

static int tell(uint64_t run, const char *command, const char *arguments) {
    static int sequence;
    char message[TEXT_CAPACITY];
    int length = snprintf(message, sizeof message,
        "{\"seq\":%d,\"type\":\"request\",\"command\":\"%s\",\"arguments\":%s}", ++sequence, command, arguments);
    require(length > 0 && (size_t) length < sizeof message, "the editor's message fits");
    return jebol_engine_tell_debugger(run, message, (size_t) length);
}

static void await_editor_told(observations *seen, const char *text) {
    pthread_mutex_lock(&seen->mutex);
    struct timespec deadline;
    clock_gettime(CLOCK_REALTIME, &deadline);
    deadline.tv_sec += 30;
    while (strstr(seen->to_editor, text) == NULL) {
        if (pthread_cond_timedwait(&seen->changed, &seen->mutex, &deadline) == ETIMEDOUT) {
            fprintf(stderr, "The editor was never told: %s\nIt was told: %s\n", text, seen->to_editor);
            require(0, "the editor is told what it was expected to be");
        }
    }
    seen->to_editor[0] = '\0';
    pthread_mutex_unlock(&seen->mutex);
}

static void debug(uint64_t run, const char *carried, const char *source, const char *breakpoints) {
    static const char app[] = "debugged.reb\n/home/a person/app";
    write_file_in(carried, "debugged.reb", source);
    require(jebol_engine_debug_next(app, sizeof app - 1), "the next run is to be debugged");
    submit(run, source);
    require(tell(run, "initialize", "{\"linesStartAt1\":true}") && tell(run, "attach", "{}"), "an editor attaches");
    char set[TEXT_CAPACITY];
    snprintf(set, sizeof set, "{\"source\":{\"path\":\"/home/a person/app/debugged.reb\"},\"breakpoints\":[%s]}",
        breakpoints);
    require(tell(run, "setBreakpoints", set) && tell(run, "configurationDone", "{}"), "breakpoints are set");
}

static void begin(uint64_t run) {
    require(jebol_engine_tell_debugger(run, NULL, 0), "the run may begin");
}

static void stop_and_look(observations *seen, const char *carried) {
    debug(65, carried, "Rebol []\ncount: 3\nprint [{count} count]\ncount\n", "{\"line\":3}");
    await_editor_told(seen, "\"command\":\"configurationDone\"");
    require(seen->output[65][0] == '\0', "a run waits for what the editor set up");
    begin(65);
    await_editor_told(seen, "\"reason\":\"breakpoint\"");
    require(tell(65, "stackTrace", "{\"threadId\":1}"), "the calls are asked for");
    await_editor_told(seen, "/home/a person/app/debugged.reb");
    require(tell(65, "evaluate", "{\"expression\":\"count: 42\"}"), "a value is changed");
    await_editor_told(seen, "\"result\":\"42\"");
    require(seen->output[65][0] == '\0', "a held run does not go on by itself");
    require(tell(65, "continue", "{}"), "the run is let go on");
    await_finished(seen, 65);
    require_text(seen->output[65], "count 42\n", "the script goes on with the value it was given");
    require_text(seen->result[65], "42", "a debugged run ends as any other");
    require(!tell(65, "threads", "{}"), "a run that is over takes no message");
}

static void pause_in_loop(observations *seen, const char *carried) {
    debug(66, carried, "Rebol []\nprint {looping}\nforever [1 + 1]\n", "");
    begin(66);
    await_printed(seen, 66, "looping");
    require(tell(66, "pause", "{\"threadId\":1}"), "a run in a loop is asked to pause");
    await_editor_told(seen, "\"reason\":\"pause\"");
    require(jebol_engine_stop(66), "a held run can be stopped");
    await_finished(seen, 66);
    require_text(seen->conclusion[66], "CANCELLED", "stopping a held run ends it");
}

static void hear_while_waiting(observations *seen, const char *carried) {
    debug(67, carried, "Rebol []\nprint {waiting}\nwait 60\n", "");
    begin(67);
    await_printed(seen, 67, "waiting");
    require(tell(67, "threads", "{}"), "a run that waits is asked something");
    await_editor_told(seen, "\"command\":\"threads\"");
    require(tell(67, "disconnect", "{\"terminateDebuggee\":true}"), "the editor ends the app");
    await_finished(seen, 67);
    require_text(seen->conclusion[67], "CANCELLED", "the editor can end a run that waits");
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
    char carried[PATH_MAX];
    require(strlen(argv[1]) + 9 < sizeof carried, "the root's path leaves room for the carried folder's");
    snprintf(carried, sizeof carried, "%s-carried", argv[1]);
    require(mkdir(carried, 0700) == 0, "the carried app's folder is made");
    write_file_in(carried, "carried.txt", "from the bundle");
    write_file_in(carried, "shared.txt", "carried");
    require(jebol_engine_carry(carried, "200.40.40", "r3-2010"), "a carried app is given before startup");
    jebol_engine_status startup = jebol_engine_start(argv[1], 128 * mib, 1024 * 1024, receive, &seen);
    require(!jebol_engine_carry(carried, NULL, NULL), "a carried app cannot be given once the runtime runs");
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
    static const char resumed[] = "print rejoin [{after } mold current-place] go 'third";
    require(jebol_engine_submit_at(18, resumed, strlen(resumed), "second", 6), "a script is accepted at a place");
    await_finished(&seen, 18);
    require(seen.drawings[18] == 0, "a picture belongs to the run that painted it");
    require_text(seen.output[18], "after [second]\n", "a script submitted at a place starts there");
    require_text(seen.place[18], "third", "the place a script goes to is reported");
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
        "print {listening} wait [system/ports/event 30] reduce [to word! heard/type heard/data attempt [read/string %rang.txt]]");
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
    submit(34, "read clipboard://");
    asked_question question = await_question(&seen, 1);
    require(question.run == 34 && question.kind == JEBOL_QUESTION_CLIPBOARD_READ && question.text[0] == '\0',
        "reading the clipboard asks the host, for the run that reads it");
    require(!answer(34, question.number + 1, "\x01wrong"), "an answer to a question not asked is refused");
    require(!answer(33, question.number, "\x01wrong"), "an answer for another run is refused");
    require(answer(34, question.number, "\x01pasted"), "the host's answer is accepted");
    require(!answer(34, question.number, "\x01" "again"), "a question is answered once");
    await_finished(&seen, 34);
    require_text(seen.result[34], "\"pasted\"", "the clipboard's text is what the host answered");
    submit(35, "write clipboard:// {copied} reduce [read clipboard:// attempt [read clipboard://] "
        "(e: try [read clipboard://] e/id)]");
    question = await_question(&seen, 2);
    require(question.kind == JEBOL_QUESTION_CLIPBOARD_WRITE && strcmp(question.text, "copied") == 0,
        "writing the clipboard hands the host the text");
    require(answer(35, question.number, "\x01"), "the write is answered");
    question = await_question(&seen, 3);
    require(answer(35, question.number, "\x00"), "a read the host cannot give is answered");
    question = await_question(&seen, 4);
    require(answer(35, question.number, "\x02the app is not in front"), "a refused read is answered");
    question = await_question(&seen, 5);
    require(answer(35, question.number, "\x02still not in front"), "a refused read is answered");
    await_finished(&seen, 35);
    require_text(seen.result[35], "[_ _ read-error]",
        "a read the host cannot give is none, and a refused one is a read error");
    submit(36, "print {asking} read clipboard://");
    await_question(&seen, 6);
    require(jebol_engine_stop(36), "a script waiting for an answer can be stopped");
    await_finished(&seen, 36);
    require_text(seen.conclusion[36], "CANCELLED", "a stopped question ends its run as cancelled");
    submit(37, "read clipboard://");
    question = await_question(&seen, 7);
    require(jebol_engine_post(37, JEBOL_EVENT_ESCAPE, NULL, 0), "an escape reaches a script waiting for an answer");
    await_finished(&seen, 37);
    require_text(seen.conclusion[37], "HALTED", "an escape ends the wait for an answer");
    submit(38, "1 + 1");
    await_finished(&seen, 38);
    require(!answer(37, question.number, "\x01late"), "an answer after its run has ended is refused");
    require_text(seen.result[38], "2", "an unanswered question leaves nothing behind for the next run");
    submit(40, "reduce [request-password request-password]");
    question = await_question(&seen, 8);
    require(question.kind == JEBOL_QUESTION_PASSWORD, "a password is asked of the host's own dialog");
    require(answer(40, question.number, "\x01s3cret"), "a password is answered");
    question = await_question(&seen, 9);
    require(answer(40, question.number, "\x00"), "a declined password is answered");
    await_finished(&seen, 40);
    require_text(seen.result[40], "[\"s3cret\" _]", "the password typed is the answer, and a declined one is none");
    submit(41, "reduce [request-color/default 10.20.30 request-color]");
    question = await_question(&seen, 10);
    require(question.kind == JEBOL_QUESTION_COLOUR && strcmp(question.text, "10 20 30") == 0,
        "a colour is asked with the colour suggested");
    require(answer(41, question.number, "\x01" "1 2 3"), "a colour is answered");
    question = await_question(&seen, 11);
    require(question.text[0] == '\0', "a colour asked with none suggested says none");
    require(answer(41, question.number, "\x00"), "a declined colour is answered");
    await_finished(&seen, 41);
    require_text(seen.result[41], "[1.2.3 _]", "the colour chosen is a tuple, and a declined one is none");
    submit(42, "write %shown.txt {shown} browse https://example.org/page browse %shown.txt "
        "e: try [browse %missing.txt] e/id");
    question = await_question(&seen, 12);
    require(question.kind == JEBOL_QUESTION_BROWSE && strcmp(question.text, "https://example.org/page") == 0,
        "a url is handed to the host to open");
    require(answer(42, question.number, "\x01"), "the url is opened");
    question = await_question(&seen, 13);
    size_t shown = strlen(question.text);
    require(question.text[0] == '/' && shown > 10 && strcmp(question.text + shown - 10, "/shown.txt") == 0,
        "a file is handed to the host by its whole path");
    require(answer(42, question.number, "\x01"), "the file is shown");
    await_finished(&seen, 42);
    require_text(seen.result[42], "cannot-open", "a file that is not there is refused before the host is asked");
    require(seen.questions == 13, "nothing is asked for a missing file");
    char elsewhere[PATH_MAX / 2], picked_file[PATH_MAX], picked_folder[PATH_MAX / 2 + 8], picks[PATH_MAX],
        table[3 * PATH_MAX];
    snprintf(elsewhere, sizeof elsewhere, "%s-elsewhere", argv[1]);
    snprintf(picked_file, sizeof picked_file, "%s/notes.txt", elsewhere);
    snprintf(picked_folder, sizeof picked_folder, "%s/box", elsewhere);
    snprintf(picks, sizeof picks, "%s-picks", argv[1]);
    require(mkdir(elsewhere, 0700) == 0 || errno == EEXIST, "a folder outside the root is made");
    require(mkdir(picked_folder, 0700) == 0 || errno == EEXIST, "a folder to pick is made");
    write_text(picked_file, "outside");
    snprintf(table, sizeof table, "1\tnotes.txt\t%s\tfile\n2\tbox\t%s\tfolder\n", picked_file, picked_folder);
    write_text(picks, table);
    submit(44, "f: request-file reduce [f read/string f write f {changed} exists? %/picked/1/other.txt "
        "read %/picked/ read %/picked/1/]");
    question = await_question(&seen, 14);
    require(question.kind == JEBOL_QUESTION_FILES && strncmp(question.text, "open\none\n", 9) == 0,
        "a file is asked for, to open, one of it");
    require(answer(44, question.number, "\x01/picked/1/notes.txt"), "a file is picked");
    await_finished(&seen, 44);
    require_text(seen.result[44], "[%/picked/1/notes.txt \"outside\" %/picked/1/notes.txt _ [%1/ %2/] [%notes.txt]]",
        "a picked file is read where it is, beside nothing else, under a number of its own");
    require_file(picked_file, "changed", "a write to a picked file reaches the file itself");
    submit(45, "d: request-dir write join d %inner.txt {in} reduce [d sort read d request-file/save request-file]");
    question = await_question(&seen, 15);
    require(question.kind == JEBOL_QUESTION_FOLDER, "a folder is asked for");
    require(answer(45, question.number, "\x01/picked/2/box/"), "a folder is picked");
    question = await_question(&seen, 16);
    require(question.kind == JEBOL_QUESTION_FILES && strncmp(question.text, "save\none\n", 9) == 0,
        "a file is asked for, to save");
    require(answer(45, question.number, "\x00"), "saving is declined");
    question = await_question(&seen, 17);
    require(answer(45, question.number, "\x00"), "opening is declined");
    await_finished(&seen, 45);
    require_text(seen.result[45], "[%/picked/2/box/ [%inner.txt] _ _]",
        "a file written in a picked folder is listed there, and a declined pick is none");
    char inner[PATH_MAX];
    snprintf(inner, sizeof inner, "%s/inner.txt", picked_folder);
    require_file(inner, "in", "a write in a picked folder reaches the folder itself");
    submit(46, "heard: copy [] n: open notification:// "
        "n/awake: func [event] [append heard reduce [to word! event/type event/data] true] "
        "write n [title: {New message} body: {From Sam} tag: {inbox}] print {shown} wait [n 30] close n heard");
    question = await_question(&seen, 18);
    require(question.kind == JEBOL_QUESTION_NOTIFY && strcmp(question.text, "tinbox\nNew message\nFrom Sam") == 0,
        "a notification is handed to the host as its key, title and body");
    require(answer(46, question.number, "\x01"), "the notification is shown");
    await_printed(&seen, 46, "shown");
    require(!jebol_engine_fire(JEBOL_FIRING_NOTIFICATION_CLICKED, "", 0), "a click names its notification");
    require(jebol_engine_fire(JEBOL_FIRING_NOTIFICATION_CLICKED, "tinbox", 6), "a click is accepted");
    await_finished(&seen, 46);
    require_text(seen.result[46], "[active \"inbox\"]", "a click is an active event carrying the tag");
    require(seen.questions == 18, "a notification the user clicked is not taken back when its port closes");
    await_firings_handled(&seen, 4);
    submit(47, "collect [loop 2 [e: try [write notification:// [title: {a}]] keep e/id]]");
    question = await_question(&seen, 19);
    require(answer(47, question.number, "\x00"), "the user's refusal is answered");
    question = await_question(&seen, 20);
    require(answer(47, question.number, "\x02notifications are switched off"), "a refusal of the host's is answered");
    await_finished(&seen, 47);
    require_text(seen.result[47], "[cannot-open no-service]",
        "a notification the user refuses cannot be opened, and one the host cannot show is no service");
    submit(48, "n: open notification:// write n [title: {taken} tag: {t}] close n");
    question = await_question(&seen, 21);
    require(answer(48, question.number, "\x01"), "the notification is shown");
    question = await_question(&seen, 22);
    require(question.kind == JEBOL_QUESTION_TAKE_BACK_NOTIFICATION && strcmp(question.text, "tt") == 0,
        "closing the port takes back what it showed, by its key");
    require(answer(48, question.number, "\x01"), "the notification is taken back");
    await_finished(&seen, 48);
    require(jebol_engine_fire(JEBOL_FIRING_NOTIFICATION_DISMISSED, "tgone", 5), "a dismissal is accepted while idle");
    await_firings_handled(&seen, 5);
    require(jebol_engine_fire(JEBOL_FIRING_NOTIFICATION_CLICKED, "tlater", 6), "a click is accepted while idle");
    await_firings_handled(&seen, 6);
    submit(49, "heard: copy [] n: open notification:// "
        "n/awake: func [event] [append heard reduce [to word! event/type event/data] false] wait [n 0.5] close n heard");
    await_finished(&seen, 49);
    require_text(seen.result[49], "[close \"gone\" active \"later\"]",
        "a dismissal and a click while no script listens are kept, in order, for the next port opened");
    submit(50, "here: read location://fine "
        "reduce [here/latitude here/longitude here/accuracy here/altitude here/precision here/time/year]");
    question = await_question(&seen, 23);
    require(question.kind == JEBOL_QUESTION_LOCATION_READ && strcmp(question.text, "fine\nin-use\n30000") == 0,
        "a position is asked for at its precision, in use, within the port's timeout");
    require(answer(50, question.number, "\x01" "52.5163 13.3777 12.5 34.0 1796637015000 fine"),
        "a position is answered");
    await_finished(&seen, 50);
    require_text(seen.result[50], "[52.5163 13.3777 12.5 34.0 fine 2026]",
        "the position read is the host's, with its time and precision");
    submit(51, "collect [e: try [read location://coarse] keep e/id e: try [read location://always] keep e/id "
        "e: try [read location://] keep e/id here: read location:// keep here/altitude keep here/precision]");
    question = await_question(&seen, 24);
    require(strcmp(question.text, "coarse\nin-use\n30000") == 0, "a coarse position is asked for");
    require(answer(51, question.number, "\x03"), "no position in time is answered");
    question = await_question(&seen, 25);
    require(strcmp(question.text, "coarse\nalways\n30000") == 0, "a position always is asked for");
    require(answer(51, question.number, "\x00"), "the user's refusal is answered");
    question = await_question(&seen, 26);
    require(answer(51, question.number, "\x02location is off"), "a host that cannot locate answers why");
    question = await_question(&seen, 27);
    require(answer(51, question.number, "\x01" "1.5 2.5 3000 none 0 coarse"), "a coarse position is answered");
    await_finished(&seen, 51);
    require_text(seen.result[51], "[timeout cannot-open no-service _ coarse]",
        "no position in time is a timeout, the user's refusal cannot-open, and a host's no-service");
    submit(52, "heard: copy [] p: open location://fine/always "
        "p/awake: func [event] [append heard reduce [to word! event/type p/data/latitude] true] "
        "print {watching} wait [p 30] close p heard");
    question = await_question(&seen, 28);
    require(question.kind == JEBOL_QUESTION_LOCATION_WATCH && strcmp(question.text, "1\nfine\nalways") == 0,
        "a watch is asked for by its number, precision and whether always");
    require(answer(52, question.number, "\x01"), "the watch is started");
    await_printed(&seen, 52, "watching");
    const char *moved = "1 48.8584 2.2945 5 none 1796637015000 fine";
    require(jebol_engine_fire(JEBOL_FIRING_LOCATION_MOVED, moved, strlen(moved)), "a move is accepted");
    question = await_question(&seen, 29);
    require(question.kind == JEBOL_QUESTION_LOCATION_STOP && strcmp(question.text, "1") == 0,
        "closing the port stops its watch");
    require(answer(52, question.number, "\x01"), "the watch is stopped");
    await_finished(&seen, 52);
    require_text(seen.result[52], "[read 48.8584]", "a move is a read event with the newest position");
    await_firings_handled(&seen, 7);
    submit(53, "heard: copy [] p: open location:// p/awake: func [event] [append heard to word! event/type true] "
        "print {watching again} wait [p 30] reduce [heard open? p]");
    question = await_question(&seen, 30);
    require(strcmp(question.text, "2\ncoarse\nin-use") == 0, "each watch has a number of its own");
    require(answer(53, question.number, "\x01"), "the watch is started");
    await_printed(&seen, 53, "watching again");
    const char *lost = "2 location was switched off";
    require(jebol_engine_fire(JEBOL_FIRING_LOCATION_LOST, lost, strlen(lost)), "a loss is accepted");
    await_finished(&seen, 53);
    require_text(seen.result[53], "[[error] #(false)]", "losing location is an error event and closes the port");
    require(seen.questions == 30, "a watch that lost location is not asked to stop");
    const char *two_cameras = "\x01" "1\tBack Camera\tback\n2\tFront Camera\tfront";
    submit(54, "cams: query camera:// 'devices reduce [length? cams cams/1/id cams/1/name cams/2/facing]");
    question = await_question(&seen, 31);
    require(question.kind == JEBOL_QUESTION_CAMERA_LIST, "the cameras are asked for");
    require(jebol_engine_answer(54, question.number, two_cameras, strlen(two_cameras)), "the cameras are listed");
    await_finished(&seen, 54);
    require_text(seen.result[54], "[2 1 \"Back Camera\" front]", "each camera is listed with its id, name and facing");
    submit(55, "collect [e: try [read camera://3] keep e/id e: try [read camera://] keep e/id]");
    question = await_question(&seen, 32);
    require(jebol_engine_answer(55, question.number, two_cameras, strlen(two_cameras)), "the cameras are listed");
    question = await_question(&seen, 33);
    require(question.kind == JEBOL_QUESTION_CAMERA_LIST, "a camera the device lacks is looked for before opening");
    require(jebol_engine_answer(55, question.number, two_cameras, strlen(two_cameras)), "the cameras are listed");
    question = await_question(&seen, 34);
    require(question.kind == JEBOL_QUESTION_CAMERA_OPEN && strcmp(question.text, "1\n1\n0\n0\n0") == 0,
        "a camera is opened by its stream, its id, and no size or rate asked for");
    require(answer(55, question.number, "\x02the camera is off"), "a camera the host cannot open is answered");
    await_finished(&seen, 55);
    require_text(seen.result[55], "[cannot-open no-service]",
        "a camera the device lacks cannot be opened, and one the host cannot open is no service");
    const uint8_t red_then_blue[8] = {255, 0, 0, 255, 0, 0, 255, 255};
    submit(56, "shot: read [scheme: 'camera size: 640x480 rate: 15] reduce [shot/size shot/1 shot/2]");
    question = await_question(&seen, 35);
    require(jebol_engine_answer(56, question.number, two_cameras, strlen(two_cameras)), "the cameras are listed");
    question = await_question(&seen, 36);
    require(strcmp(question.text, "2\n1\n640\n480\n15.0") == 0, "a still's stream asks for the size and rate given");
    require(answer(56, question.number, "\x01" "640 480 15"), "the camera is opened");
    question = film_until_finished(&seen, 56, 2, red_then_blue, 36);
    require(question.kind == JEBOL_QUESTION_CAMERA_STOP && strcmp(question.text, "2") == 0,
        "a still stops its camera once it has its frame");
    require_text(seen.result[56], "[2x1 255.0.0.255 0.0.255.255]",
        "a still is a frame the camera sent while the script paused");
    submit(57, "cam: open camera://2 cam/awake: func [event] [true] print {streaming} wait [cam 30] "
        "shot: copy cam opened: query cam [:name :size :rate] close cam reduce [shot/2 opened]");
    question = await_question(&seen, 38);
    require(jebol_engine_answer(57, question.number, two_cameras, strlen(two_cameras)), "the cameras are listed");
    question = await_question(&seen, 39);
    require(strcmp(question.text, "3\n2\n0\n0\n0") == 0, "an open port's stream has a number of its own");
    require(answer(57, question.number, "\x01" "1280 720 30"), "the camera is opened");
    await_printed(&seen, 57, "streaming");
    question = film_until_finished(&seen, 57, 3, red_then_blue, 39);
    require(question.kind == JEBOL_QUESTION_CAMERA_STOP && strcmp(question.text, "3") == 0,
        "closing the port stops its camera");
    require_text(seen.result[57], "[0.0.255.255 [\"Front Camera\" 1280x720 30.0]]",
        "a frame is a read event, and the port says the camera and mode it opened");
    submit(58, "heard: copy [] cam: open camera:// cam/awake: func [event] [append heard to word! event/type true] "
        "print {filming} wait [cam 30] reduce [heard open? cam]");
    question = await_question(&seen, 41);
    require(jebol_engine_answer(58, question.number, two_cameras, strlen(two_cameras)), "the cameras are listed");
    question = await_question(&seen, 42);
    require(answer(58, question.number, "\x01" "1280 720 30"), "the camera is opened");
    await_printed(&seen, 58, "filming");
    const char *taken = "4 another app took the camera";
    require(jebol_engine_fire(JEBOL_FIRING_CAMERA_LOST, taken, strlen(taken)), "a camera's loss is accepted");
    await_finished(&seen, 58);
    require_text(seen.result[58], "[[error] #(false)]", "losing the camera is an error event and closes the port");
    require(seen.questions == 42, "a camera that was lost is not asked to stop");
    require(!jebol_engine_frame(4, 2, 1, red_then_blue, 8), "no frame is taken while no script runs");
    require(!jebol_engine_frame(4, 2, 1, red_then_blue, 7), "a frame holds four bytes a pixel");
    const char *ports = "\x01" "in\tPiano\nout\tSynth\nout\tDrums";
    submit(59, "ins: query midi:// 'devices-in p: open midi://1/2 write p #{903C40} print {open} "
        "got: #{} until [wait 0.05 append got read p 3 <= length? got] close p reduce [ins got]");
    for (int listed = 43; listed <= 45; listed++) {
        question = await_question(&seen, listed);
        require(question.kind == JEBOL_QUESTION_MIDI_LIST, "the MIDI ports are asked for");
        require(jebol_engine_answer(59, question.number, ports, strlen(ports)), "the MIDI ports are listed");
    }
    question = await_question(&seen, 46);
    require(question.kind == JEBOL_QUESTION_MIDI_OPEN && strcmp(question.text, "1\n1\n2") == 0,
        "a MIDI connection is opened by its number, its input and its output");
    require(answer(59, question.number, "\x01"), "the MIDI connection is opened");
    question = await_question(&seen, 47);
    require(question.kind == JEBOL_QUESTION_MIDI_SEND && strcmp(question.text, "1\n903c40") == 0,
        "a message is sent through its connection, in hexadecimal");
    require(answer(59, question.number, "\x01"), "the message is sent");
    await_printed(&seen, 59, "open");
    require(jebol_engine_fire(JEBOL_FIRING_MIDI_ARRIVED, "1 80", 4), "a MIDI arrival is accepted");
    require(jebol_engine_fire(JEBOL_FIRING_MIDI_ARRIVED, "1 3c00", 6), "a MIDI arrival is accepted");
    require(jebol_engine_fire(JEBOL_FIRING_MIDI_ARRIVED, "9 ff", 4), "an arrival for no connection is accepted");
    question = await_question(&seen, 48);
    require(question.kind == JEBOL_QUESTION_MIDI_CLOSE && strcmp(question.text, "1") == 0,
        "closing the port closes its connection");
    require(answer(59, question.number, "\x01"), "the connection is closed");
    await_finished(&seen, 59);
    require_text(seen.result[59], "[[\"Piano\"] #{803C00}]",
        "the inputs are listed by name, and what arrived is read in order");
    submit(62, "collect [keep query midi:// 'devices-in e: try [open midi://3] keep reduce [e/id e/arg2] "
        "e: try [open midi://1] keep reduce [e/id e/arg2]]");
    question = await_question(&seen, 49);
    require(answer(62, question.number, "\x00"), "the user declines MIDI");
    for (int listed = 50; listed <= 52; listed++) {
        question = await_question(&seen, listed);
        require(jebol_engine_answer(62, question.number, ports, strlen(ports)), "the MIDI ports are listed");
    }
    question = await_question(&seen, 53);
    require(question.kind == JEBOL_QUESTION_MIDI_OPEN, "a listed input is opened, an unlisted one refused once listed");
    require(answer(62, question.number, "\x02the source went away"), "the host cannot open it");
    await_finished(&seen, 62);
    require_text(seen.result[62], "[_ cannot-open 3 cannot-open 3]",
        "declined MIDI lists none, and an unlisted input or one the host cannot open is refused");
    submit(63, "e: try [alarm 'refused-ring [in 1 minutes] %ring.reb] "
        "reduce [e/id e/arg1 none? find mold scheduled {refused-ring}]");
    await_finished(&seen, 63);
    require_text(seen.result[63],
        "[no-service {iOS refused the alarm refused-ring, which is not present} #(true)]",
        "an alarm iOS refuses is the desktop's no-service, and is left off the schedule");
    submit(64, "reduce [read/string %carried.txt (write %shared.txt {mine} read/string %shared.txt) "
        "system/options/app-colour system/options/app-look]");
    await_finished(&seen, 64);
    require_text(seen.result[64], "[\"from the bundle\" \"mine\" 200.40.40 r3-2010]",
        "a carried app's files are read under the store, a write lands in the store, and its colour and look are declared");
    char carried_shared[PATH_MAX + 16];
    snprintf(carried_shared, sizeof carried_shared, "%s/shared.txt", carried);
    require_file(carried_shared, "carried", "a write leaves the carried app's own file as it was");
    stop_and_look(&seen, carried);
    pause_in_loop(&seen, carried);
    hear_while_waiting(&seen, carried);
    submit(68, "attempt [breakpoint] 1 + 2");
    require(!tell(68, "threads", "{}"), "a run nobody asked to debug takes no message");
    await_finished(&seen, 68);
    require_text(seen.result[68], "3", "a run after a debugged one is not held");
    submit(69, "print {shutdown} forever []");
    await_printed(&seen, 69, "shutdown");
    jebol_engine_shutdown();
    require(jebol_engine_join() == 0 && seen.stopped, "shutdown joins the one runtime thread");
    require(strcmp(seen.conclusion[69], "CANCELLED") == 0, "shutdown also stops a computing script");
    require(!jebol_engine_submit(70, "99", 2), "a stopped runtime refuses new work");
    require(!jebol_engine_debug_next("a.reb\n/a", 8), "a stopped runtime debugs nothing");
    require(!jebol_engine_fire(JEBOL_FIRING_WAKE, NULL, 0), "a stopped runtime refuses a firing");
    require(!jebol_engine_viewport(320, 240), "a stopped runtime refuses a view");
    require(!input(64, "key left"), "a stopped runtime refuses input");
    for (size_t run = 0; run < RUNS; run++) free(seen.drawing[run]);
    puts("Native interpreter bridge checks passed");
    return 0;
}
