#include "jebol_engine.h"
#include "jebol_mailbox.h"
#include <errno.h>
#include <limits.h>
#include <pthread.h>
#include <stdatomic.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <time.h>
#include <unistd.h>

#if defined(__APPLE__)
#include <TargetConditionals.h>
#if TARGET_OS_IPHONE && !TARGET_OS_SIMULATOR
#include <os/proc.h>
#endif
#endif

typedef struct {
    pthread_mutex_t mutex;
    pthread_cond_t paused;
    pthread_t thread;
    jebol_mailbox *scripts;
    jebol_mailbox *events;
    jebol_mailbox *inputs;
    jebol_mailbox *firings;
    jebol_mailbox *answers;
    jebol_message *answer;
    uint32_t last_question;
    uint32_t asked_question;
    jebol_mailbox *debugging;
    jebol_message *told;
    uint8_t *debugged;
    size_t debugged_length;
    int debugs_next;
    uint64_t debugged_run;
    jebol_message *source;
    jebol_message *event;
    char *root;
    int64_t heap_limit;
    size_t mailbox_limit;
    uint64_t latest_run;
    uint64_t pending_run;
    uint64_t active_run;
    uint64_t cancelled_run;
    int32_t viewport_wide;
    int32_t viewport_high;
    int32_t viewport_reports;
    jebol_bridge_receiver receive;
    void *context;
    jebol_offscreen_painter painter;
    void *painter_context;
    jebol_image_decoder decoder;
    jebol_image_encoder encoder;
    void *codec_context;
    uint8_t *coded;
    size_t coded_length;
    jebol_host_name_converter converter;
    void *converter_context;
    const jebol_wake_scheduler *scheduler;
    void *scheduler_context;
    uint8_t *frame;
    size_t frame_length;
    int32_t frame_stream;
    int32_t frame_wide;
    int32_t frame_high;
    char *carried;
    int started;
    int stopping;
    int joined;
} engine_state;

static engine_state engine = {.mutex = PTHREAD_MUTEX_INITIALIZER};
static atomic_int stop_requested;
static atomic_int memory_warning;
static atomic_int debugger_was_told;
static _Thread_local int runtime_thread;
static const int64_t MIB = INT64_C(1024) * 1024;
static const int32_t VIEWPORT_LARGEST = 32767;
static const size_t INPUT_LONGEST = 4096;
static const uint32_t FIRING_ARRIVED = 3;

extern int jebol_teavm_main(int argc, char **argv);

int64_t jebol_choose_heap_limit(int64_t available, int64_t requested) {
    if (available < 128 * MIB || requested < 0) return 0;
    int64_t limit = available - 64 * MIB;
    int64_t proportional = (available / 4) * 3;
    if (limit > proportional) limit = proportional;
    if (limit > 1536 * MIB) limit = 1536 * MIB;
    if (requested > 0 && limit > requested) limit = requested;
    return (limit / MIB) * MIB;
}

static int64_t available_memory(void) {
#if defined(__APPLE__) && TARGET_OS_IPHONE && !TARGET_OS_SIMULATOR
    size_t available = os_proc_available_memory();
    return available > INT64_MAX ? INT64_MAX : (int64_t) available;
#else
#if defined(_SC_AVPHYS_PAGES)
    long pages = sysconf(_SC_AVPHYS_PAGES);
#else
    long pages = sysconf(_SC_PHYS_PAGES);
#endif
    long page_size = sysconf(_SC_PAGESIZE);
    if (pages <= 0 || page_size <= 0) return 0;
    return pages > INT64_MAX / page_size ? INT64_MAX : (int64_t) pages * page_size;
#endif
}

static int on_runtime_thread(void) {
    return runtime_thread;
}

static int32_t publish(uint64_t run, jebol_bridge_kind kind, const void *bytes, size_t length) {
    pthread_mutex_lock(&engine.mutex);
    if (!on_runtime_thread() || length > engine.mailbox_limit || (length != 0 && bytes == NULL)) {
        pthread_mutex_unlock(&engine.mutex);
        return -1;
    }
    jebol_bridge_receiver receive = engine.receive;
    void *context = engine.context;
    pthread_mutex_unlock(&engine.mutex);
    uint8_t *copy = length == 0 ? NULL : malloc(length);
    if (length != 0 && copy == NULL) return -1;
    if (length != 0) memcpy(copy, bytes, length);
    receive(context, run, kind, copy, length);
    free(copy);
    return (int32_t) length;
}

static void release_event(void) {
    jebol_message_release(engine.event);
    engine.event = NULL;
}

static void release_told(void) {
    jebol_message_release(engine.told);
    engine.told = NULL;
}

static void drop_frame(void) {
    free(engine.frame);
    engine.frame = NULL;
    engine.frame_length = 0;
}

static void discard_events(void) {
    release_event();
    drop_frame();
    jebol_message *message;
    while ((message = jebol_mailbox_try_take(engine.events)) != NULL) jebol_message_release(message);
    while ((message = jebol_mailbox_try_take(engine.inputs)) != NULL) jebol_message_release(message);
    jebol_message_release(engine.answer);
    engine.answer = NULL;
    while ((message = jebol_mailbox_try_take(engine.answers)) != NULL) jebol_message_release(message);
    engine.asked_question = 0;
}

static void *run_runtime(void *unused) {
    (void) unused;
    runtime_thread = 1;
    char *arguments[] = {"jebol", "--bridge", NULL};
    jebol_teavm_main(2, arguments);
    jebol_engine_shutdown();
    publish(0, JEBOL_BRIDGE_STOPPED, NULL, 0);
    runtime_thread = 0;
    return NULL;
}

static int initialize_pause(void) {
    pthread_condattr_t attributes;
    if (pthread_condattr_init(&attributes) != 0) return -1;
#if !defined(__APPLE__)
    if (pthread_condattr_setclock(&attributes, CLOCK_MONOTONIC) != 0) {
        pthread_condattr_destroy(&attributes);
        return -1;
    }
#endif
    int result = pthread_cond_init(&engine.paused, &attributes);
    pthread_condattr_destroy(&attributes);
    return result;
}

static void release_storage(void) {
    jebol_message_release(engine.source);
    engine.source = NULL;
    release_event();
    jebol_mailbox_destroy(engine.scripts);
    jebol_mailbox_destroy(engine.events);
    jebol_mailbox_destroy(engine.inputs);
    jebol_mailbox_destroy(engine.firings);
    jebol_message_release(engine.answer);
    engine.answer = NULL;
    jebol_mailbox_destroy(engine.answers);
    engine.answers = NULL;
    jebol_mailbox_destroy(engine.debugging);
    engine.debugging = NULL;
    release_told();
    free(engine.debugged);
    engine.debugged = NULL;
    engine.debugged_length = 0;
    drop_frame();
    engine.scripts = NULL;
    engine.events = NULL;
    engine.inputs = NULL;
    engine.firings = NULL;
    free(engine.root);
    engine.root = NULL;
}

static int is_carried_part_well_formed(const char *part) {
    return part == NULL || (strlen(part) <= 4096 && strchr(part, '\n') == NULL);
}

int jebol_engine_carry(const char *folder, const char *colour, const char *look) {
    pthread_mutex_lock(&engine.mutex);
    int accepted = !engine.started && folder != NULL && folder[0] != '\0'
        && is_carried_part_well_formed(folder) && is_carried_part_well_formed(colour)
        && is_carried_part_well_formed(look);
    if (accepted) {
        size_t length = strlen(folder) + strlen(colour ? colour : "") + strlen(look ? look : "") + 3;
        char *described = malloc(length);
        accepted = described != NULL;
        if (accepted) {
            snprintf(described, length, "%s\n%s\n%s", folder, colour ? colour : "", look ? look : "");
            free(engine.carried);
            engine.carried = described;
        }
    }
    pthread_mutex_unlock(&engine.mutex);
    return accepted;
}

jebol_engine_status jebol_engine_start(const char *root, int64_t requested_heap,
        size_t mailbox_limit, jebol_bridge_receiver receive, void *context) {
    pthread_mutex_lock(&engine.mutex);
    if (engine.started) {
        pthread_mutex_unlock(&engine.mutex);
        return JEBOL_ENGINE_ALREADY_STARTED;
    }
    if (root == NULL || root[0] == '\0' || strlen(root) > 4096 || receive == NULL
            || mailbox_limit == 0 || mailbox_limit > INT32_MAX || requested_heap < 0
            || (requested_heap != 0 && requested_heap < MIB)) {
        pthread_mutex_unlock(&engine.mutex);
        return JEBOL_ENGINE_INVALID_CONFIGURATION;
    }
    engine.heap_limit = jebol_choose_heap_limit(available_memory(), requested_heap);
    if (engine.heap_limit == 0) {
        pthread_mutex_unlock(&engine.mutex);
        return JEBOL_ENGINE_NO_MEMORY;
    }
    engine.root = strdup(root);
    engine.scripts = jebol_mailbox_create(mailbox_limit);
    engine.events = jebol_mailbox_create(mailbox_limit);
    engine.inputs = jebol_mailbox_create(mailbox_limit);
    engine.firings = jebol_mailbox_create(mailbox_limit);
    engine.answers = jebol_mailbox_create(mailbox_limit);
    engine.debugging = jebol_mailbox_create(mailbox_limit);
    if (engine.root == NULL || engine.scripts == NULL || engine.events == NULL || engine.inputs == NULL
            || engine.firings == NULL || engine.answers == NULL || engine.debugging == NULL) {
        release_storage();
        pthread_mutex_unlock(&engine.mutex);
        return JEBOL_ENGINE_NO_MEMORY;
    }
    if (initialize_pause() != 0) {
        release_storage();
        pthread_mutex_unlock(&engine.mutex);
        return JEBOL_ENGINE_THREAD_FAILED;
    }
    engine.mailbox_limit = mailbox_limit;
    engine.receive = receive;
    engine.context = context;
    engine.started = 1;
    atomic_store_explicit(&stop_requested, 0, memory_order_release);
    if (pthread_create(&engine.thread, NULL, run_runtime, NULL) != 0) {
        engine.started = 0;
        pthread_cond_destroy(&engine.paused);
        release_storage();
        pthread_mutex_unlock(&engine.mutex);
        return JEBOL_ENGINE_THREAD_FAILED;
    }
    pthread_mutex_unlock(&engine.mutex);
    return JEBOL_ENGINE_STARTED;
}

int jebol_engine_submit(uint64_t run, const void *source, size_t length) {
    return jebol_engine_submit_at(run, source, length, NULL, 0);
}

int jebol_engine_submit_at(uint64_t run, const void *source, size_t length, const void *place, size_t place_length) {
    if (place_length > INPUT_LONGEST || (place_length != 0 && place == NULL) || (length != 0 && source == NULL)
            || length > SIZE_MAX - place_length) return 0;
    size_t whole = place_length + length;
    uint8_t *placed = malloc(whole == 0 ? 1 : whole);
    if (placed == NULL) return 0;
    if (place_length != 0) memcpy(placed, place, place_length);
    if (length != 0) memcpy(placed + place_length, source, length);
    pthread_mutex_lock(&engine.mutex);
    int refused = !engine.started || engine.stopping || run == 0 || run > INT64_MAX || run <= engine.latest_run
        || jebol_mailbox_send(engine.scripts, run, (uint32_t) place_length, placed, whole) != JEBOL_MESSAGE_ACCEPTED;
    free(placed);
    if (refused) {
        pthread_mutex_unlock(&engine.mutex);
        return 0;
    }
    engine.latest_run = run;
    engine.pending_run = run;
    engine.debugged_run = engine.debugs_next ? run : 0;
    engine.debugs_next = 0;
    if (engine.active_run != 0) atomic_store_explicit(&stop_requested, 1, memory_order_release);
    pthread_cond_broadcast(&engine.paused);
    pthread_mutex_unlock(&engine.mutex);
    return 1;
}

int jebol_engine_debug_next(const void *entry_and_folders, size_t length) {
    if (entry_and_folders == NULL || length == 0 || length > INPUT_LONGEST) return 0;
    uint8_t *copy = malloc(length);
    if (copy == NULL) return 0;
    memcpy(copy, entry_and_folders, length);
    pthread_mutex_lock(&engine.mutex);
    int accepted = engine.started && !engine.stopping;
    if (accepted) {
        free(engine.debugged);
        engine.debugged = copy;
        engine.debugged_length = length;
        engine.debugs_next = 1;
    }
    pthread_mutex_unlock(&engine.mutex);
    if (!accepted) free(copy);
    return accepted;
}

int jebol_engine_tell_debugger(uint64_t run, const void *message, size_t length) {
    pthread_mutex_lock(&engine.mutex);
    int accepted = engine.started && !engine.stopping && run != 0 && run == engine.debugged_run
        && (length == 0 || message != NULL)
        && jebol_mailbox_send(engine.debugging, run, 0, message, length) == JEBOL_MESSAGE_ACCEPTED;
    if (accepted) {
        atomic_store_explicit(&debugger_was_told, 1, memory_order_release);
        pthread_cond_broadcast(&engine.paused);
    }
    pthread_mutex_unlock(&engine.mutex);
    return accepted;
}

int jebol_engine_stop(uint64_t run) {
    pthread_mutex_lock(&engine.mutex);
    int accepted = engine.started && !engine.stopping && run != 0
        && (run == engine.active_run || run == engine.pending_run);
    if (accepted) {
        if (run == engine.pending_run) engine.cancelled_run = run;
        if (run == engine.active_run) atomic_store_explicit(&stop_requested, 1, memory_order_release);
        pthread_cond_broadcast(&engine.paused);
    }
    pthread_mutex_unlock(&engine.mutex);
    return accepted;
}

int jebol_engine_post(uint64_t run, jebol_event_kind kind, const void *bytes, size_t length) {
    pthread_mutex_lock(&engine.mutex);
    int accepted = engine.started && !engine.stopping && run != 0 && run == engine.active_run
        && !atomic_load_explicit(&stop_requested, memory_order_acquire) && length == 0
        && (kind == JEBOL_EVENT_ESCAPE || kind == JEBOL_EVENT_MEMORY_WARNING)
        && jebol_mailbox_send(engine.events, run, (uint32_t) kind, bytes, length) == JEBOL_MESSAGE_ACCEPTED;
    if (accepted) {
        if (kind == JEBOL_EVENT_MEMORY_WARNING) atomic_store_explicit(&memory_warning, 1, memory_order_release);
        pthread_cond_broadcast(&engine.paused);
    }
    pthread_mutex_unlock(&engine.mutex);
    return accepted;
}

int jebol_engine_memory_warning(void) {
    pthread_mutex_lock(&engine.mutex);
    int accepted = engine.started && !engine.stopping
        && jebol_mailbox_send(engine.scripts, 0, JEBOL_EVENT_MEMORY_WARNING, NULL, 0) == JEBOL_MESSAGE_ACCEPTED;
    if (accepted) {
        atomic_store_explicit(&memory_warning, 1, memory_order_release);
        pthread_cond_broadcast(&engine.paused);
    }
    pthread_mutex_unlock(&engine.mutex);
    return accepted;
}

int jebol_engine_viewport(int32_t wide, int32_t high) {
    pthread_mutex_lock(&engine.mutex);
    int accepted = engine.started && !engine.stopping && wide > 0 && high > 0
        && wide <= VIEWPORT_LARGEST && high <= VIEWPORT_LARGEST;
    if (accepted) {
        engine.viewport_wide = wide;
        engine.viewport_high = high;
        engine.viewport_reports = engine.viewport_reports == INT32_MAX ? 1 : engine.viewport_reports + 1;
        pthread_cond_broadcast(&engine.paused);
    }
    pthread_mutex_unlock(&engine.mutex);
    return accepted;
}

int jebol_engine_input(uint64_t run, const void *line, size_t length) {
    pthread_mutex_lock(&engine.mutex);
    int accepted = engine.started && !engine.stopping && run != 0 && run == engine.active_run
        && !atomic_load_explicit(&stop_requested, memory_order_acquire)
        && length != 0 && length <= INPUT_LONGEST && line != NULL
        && jebol_mailbox_send(engine.inputs, run, 0, line, length) == JEBOL_MESSAGE_ACCEPTED;
    if (accepted) pthread_cond_broadcast(&engine.paused);
    pthread_mutex_unlock(&engine.mutex);
    return accepted;
}

void jebol_engine_paint_offscreen_with(jebol_offscreen_painter painter, void *context) {
    pthread_mutex_lock(&engine.mutex);
    engine.painter = painter;
    engine.painter_context = context;
    pthread_mutex_unlock(&engine.mutex);
}

void jebol_engine_code_images_with(jebol_image_decoder decoder, jebol_image_encoder encoder, void *context) {
    pthread_mutex_lock(&engine.mutex);
    engine.decoder = decoder;
    engine.encoder = encoder;
    engine.codec_context = context;
    pthread_mutex_unlock(&engine.mutex);
}

void jebol_engine_convert_host_names_with(jebol_host_name_converter converter, void *context) {
    pthread_mutex_lock(&engine.mutex);
    engine.converter = converter;
    engine.converter_context = context;
    pthread_mutex_unlock(&engine.mutex);
}

void jebol_engine_schedule_wakes_with(const jebol_wake_scheduler *scheduler, void *context) {
    pthread_mutex_lock(&engine.mutex);
    engine.scheduler = scheduler;
    engine.scheduler_context = context;
    pthread_mutex_unlock(&engine.mutex);
}

static int is_firing_well_formed(jebol_firing_kind kind, const void *name, size_t length) {
    if (kind == JEBOL_FIRING_WAKE) return length == 0;
    return (kind == JEBOL_FIRING_ALARM || kind == JEBOL_FIRING_NOTIFICATION_CLICKED
            || kind == JEBOL_FIRING_NOTIFICATION_DISMISSED || kind == JEBOL_FIRING_LOCATION_MOVED
            || kind == JEBOL_FIRING_LOCATION_LOST || kind == JEBOL_FIRING_CAMERA_LOST
            || kind == JEBOL_FIRING_MIDI_ARRIVED)
        && name != NULL && length != 0 && length <= INPUT_LONGEST;
}

int jebol_engine_fire(jebol_firing_kind kind, const void *name, size_t length) {
    pthread_mutex_lock(&engine.mutex);
    int accepted = engine.started && !engine.stopping && is_firing_well_formed(kind, name, length)
        && jebol_mailbox_send(engine.firings, 0, (uint32_t) kind, name, length) == JEBOL_MESSAGE_ACCEPTED
        && jebol_mailbox_send(engine.scripts, 0, FIRING_ARRIVED, NULL, 0) == JEBOL_MESSAGE_ACCEPTED;
    if (accepted) pthread_cond_broadcast(&engine.paused);
    pthread_mutex_unlock(&engine.mutex);
    return accepted;
}

int jebol_engine_frame(int32_t stream, int32_t wide, int32_t high, const void *pixels, size_t length) {
    if (stream <= 0 || wide <= 0 || high <= 0 || pixels == NULL
        || (uint64_t) wide * (uint64_t) high > INT32_MAX / 4 || length != (size_t) wide * (size_t) high * 4) {
        return 0;
    }
    uint8_t *copy = malloc(length);
    if (copy == NULL) return 0;
    memcpy(copy, pixels, length);
    pthread_mutex_lock(&engine.mutex);
    int accepted = engine.started && !engine.stopping && engine.active_run != 0;
    if (accepted) {
        drop_frame();
        engine.frame = copy;
        engine.frame_length = length;
        engine.frame_stream = stream;
        engine.frame_wide = wide;
        engine.frame_high = high;
        pthread_cond_broadcast(&engine.paused);
    }
    pthread_mutex_unlock(&engine.mutex);
    if (!accepted) free(copy);
    return accepted;
}

int jebol_engine_answer(uint64_t run, uint32_t question, const void *bytes, size_t length) {
    pthread_mutex_lock(&engine.mutex);
    int accepted = engine.started && !engine.stopping && run != 0 && run == engine.active_run
        && question != 0 && question == engine.asked_question && (length == 0 || bytes != NULL)
        && jebol_mailbox_send(engine.answers, run, question, bytes, length) == JEBOL_MESSAGE_ACCEPTED;
    if (accepted) {
        engine.asked_question = 0;
        pthread_cond_broadcast(&engine.paused);
    }
    pthread_mutex_unlock(&engine.mutex);
    return accepted;
}

void jebol_engine_shutdown(void) {
    pthread_mutex_lock(&engine.mutex);
    if (engine.started && !engine.stopping) {
        engine.stopping = 1;
        atomic_store_explicit(&stop_requested, 1, memory_order_release);
        jebol_mailbox_close(engine.scripts);
        jebol_mailbox_close(engine.events);
        jebol_mailbox_close(engine.inputs);
        jebol_mailbox_close(engine.firings);
        jebol_mailbox_close(engine.answers);
        jebol_mailbox_close(engine.debugging);
        pthread_cond_broadcast(&engine.paused);
    }
    pthread_mutex_unlock(&engine.mutex);
}

int jebol_engine_join(void) {
    pthread_mutex_lock(&engine.mutex);
    if (!engine.started || engine.joined || on_runtime_thread()) {
        pthread_mutex_unlock(&engine.mutex);
        return -1;
    }
    engine.joined = 1;
    pthread_t thread = engine.thread;
    pthread_mutex_unlock(&engine.mutex);
    int result = pthread_join(thread, NULL);
    pthread_mutex_lock(&engine.mutex);
    if (result == 0) {
        release_storage();
        pthread_cond_destroy(&engine.paused);
    }
    pthread_mutex_unlock(&engine.mutex);
    return result;
}

int64_t jebol_engine_heap_limit(void) {
    pthread_mutex_lock(&engine.mutex);
    int64_t limit = engine.started ? engine.heap_limit : 0;
    pthread_mutex_unlock(&engine.mutex);
    return limit;
}

int32_t jebol_bridge_next_length(void) {
    if (!on_runtime_thread()) return -1;
    jebol_message *message;
    while ((message = jebol_mailbox_take(engine.scripts)) != NULL) {
        if (message->run_id == 0 && message->kind == JEBOL_EVENT_MEMORY_WARNING) {
            jebol_message_release(message);
            return -2;
        }
        if (message->run_id == 0 && message->kind == FIRING_ARRIVED) {
            jebol_message_release(message);
            return -3;
        }
        pthread_mutex_lock(&engine.mutex);
        if (message->run_id == engine.pending_run) engine.pending_run = 0;
        int accepted = !engine.stopping && message->run_id == engine.latest_run
            && message->run_id != engine.cancelled_run;
        if (accepted) {
            engine.active_run = message->run_id;
            engine.source = message;
            discard_events();
            atomic_store_explicit(&stop_requested, 0, memory_order_release);
        }
        pthread_mutex_unlock(&engine.mutex);
        if (accepted) return (int32_t) (message->length - message->kind);
        publish(message->run_id, JEBOL_BRIDGE_FINISHED, "CANCELLED", 9);
        jebol_message_release(message);
    }
    return -1;
}

int32_t jebol_bridge_copy_place(void *out, int32_t capacity) {
    if (!on_runtime_thread() || engine.source == NULL || capacity < 0
            || engine.source->kind > (uint32_t) capacity
            || (engine.source->kind != 0 && out == NULL)) return -1;
    if (engine.source->kind != 0) memcpy(out, engine.source->bytes, engine.source->kind);
    return (int32_t) engine.source->kind;
}

int32_t jebol_bridge_copy_source(void *out, int32_t capacity) {
    if (!on_runtime_thread() || engine.source == NULL || capacity < 0) return -1;
    size_t length = engine.source->length - engine.source->kind;
    if (length > (size_t) capacity || (length != 0 && out == NULL)) return -1;
    if (length != 0) memcpy(out, engine.source->bytes + engine.source->kind, length);
    jebol_message_release(engine.source);
    engine.source = NULL;
    return (int32_t) length;
}

int32_t jebol_bridge_copy_root(void *out, int32_t capacity) {
    if (!on_runtime_thread() || capacity < 0 || out == NULL) return -1;
    size_t length = strlen(engine.root);
    if (length > (size_t) capacity) return -1;
    memcpy(out, engine.root, length);
    return (int32_t) length;
}

int32_t jebol_bridge_copy_carried(void *out, int32_t capacity) {
    if (!on_runtime_thread() || capacity < 0 || out == NULL) return -1;
    if (engine.carried == NULL) return 0;
    size_t length = strlen(engine.carried);
    if (length > (size_t) capacity) return -1;
    memcpy(out, engine.carried, length);
    return (int32_t) length;
}

int32_t jebol_bridge_copy_debugged(void *out, int32_t capacity) {
    if (!on_runtime_thread() || capacity < 0 || out == NULL) return -1;
    pthread_mutex_lock(&engine.mutex);
    int32_t length = 0;
    if (engine.active_run != 0 && engine.active_run == engine.debugged_run) {
        length = engine.debugged_length > (size_t) capacity ? -1 : (int32_t) engine.debugged_length;
        if (length > 0) memcpy(out, engine.debugged, engine.debugged_length);
    }
    pthread_mutex_unlock(&engine.mutex);
    return length;
}

int32_t jebol_bridge_told_length(void) {
    if (!atomic_load_explicit(&debugger_was_told, memory_order_acquire) || !on_runtime_thread()) return -1;
    pthread_mutex_lock(&engine.mutex);
    while (engine.told == NULL && (engine.told = jebol_mailbox_try_take(engine.debugging)) != NULL) {
        if (engine.told->run_id != engine.active_run) release_told();
    }
    if (engine.told == NULL) atomic_store_explicit(&debugger_was_told, 0, memory_order_release);
    int32_t length = engine.told == NULL || engine.told->length > INT32_MAX ? -1 : (int32_t) engine.told->length;
    pthread_mutex_unlock(&engine.mutex);
    return length;
}

int32_t jebol_bridge_take_told(void *out, int32_t capacity) {
    if (!on_runtime_thread() || engine.told == NULL || capacity < 0
            || engine.told->length != (size_t) capacity || (capacity != 0 && out == NULL)) return -1;
    if (capacity != 0) memcpy(out, engine.told->bytes, engine.told->length);
    release_told();
    return capacity;
}

int32_t jebol_bridge_should_stop(void) {
    return atomic_load_explicit(&stop_requested, memory_order_acquire);
}

int32_t jebol_bridge_take_memory_warning(void) {
    if (!atomic_load_explicit(&memory_warning, memory_order_acquire) || !on_runtime_thread()) return 0;
    return atomic_exchange_explicit(&memory_warning, 0, memory_order_acq_rel);
}

static int prefetch_event(void) {
    if (engine.event != NULL) return 1;
    while ((engine.event = jebol_mailbox_try_take(engine.events)) != NULL) {
        if (engine.event->run_id == engine.active_run) return 1;
        release_event();
    }
    return 0;
}

int32_t jebol_bridge_pause(int32_t milliseconds) {
    if (!on_runtime_thread() || milliseconds <= 0) return 0;
    if (milliseconds > 10) milliseconds = 10;
    pthread_mutex_lock(&engine.mutex);
    int result = 0;
    if (!engine.stopping && !jebol_bridge_should_stop() && !prefetch_event()) {
        struct timespec deadline;
#if defined(__APPLE__)
        deadline.tv_sec = 0;
        deadline.tv_nsec = milliseconds * 1000000L;
        result = pthread_cond_timedwait_relative_np(&engine.paused, &engine.mutex, &deadline);
#else
        clock_gettime(CLOCK_MONOTONIC, &deadline);
        deadline.tv_nsec += milliseconds * 1000000L;
        if (deadline.tv_nsec >= 1000000000L) {
            deadline.tv_sec++;
            deadline.tv_nsec -= 1000000000L;
        }
        result = pthread_cond_timedwait(&engine.paused, &engine.mutex, &deadline);
#endif
    }
    pthread_mutex_unlock(&engine.mutex);
    return result == ETIMEDOUT;
}

void jebol_bridge_wake(void) {
    pthread_mutex_lock(&engine.mutex);
    if (engine.started && !engine.joined) pthread_cond_broadcast(&engine.paused);
    pthread_mutex_unlock(&engine.mutex);
}

int32_t jebol_bridge_next_event(void) {
    if (!on_runtime_thread()) return 0;
    pthread_mutex_lock(&engine.mutex);
    int32_t kind = 0;
    if (!engine.stopping && !jebol_bridge_should_stop() && prefetch_event()) {
        kind = (int32_t) engine.event->kind;
        release_event();
    }
    pthread_mutex_unlock(&engine.mutex);
    return kind;
}

void jebol_bridge_ready(void) {
    publish(0, JEBOL_BRIDGE_READY, NULL, 0);
}

static int32_t publish_for_active_run(jebol_bridge_kind kind, const void *bytes, int32_t length) {
    if (length < 0) return -1;
    pthread_mutex_lock(&engine.mutex);
    uint64_t run = engine.active_run;
    pthread_mutex_unlock(&engine.mutex);
    return publish(run, kind, bytes, (size_t) length);
}

int32_t jebol_bridge_print(const void *bytes, int32_t length) {
    return publish_for_active_run(JEBOL_BRIDGE_OUTPUT, bytes, length);
}

int32_t jebol_bridge_result(const void *bytes, int32_t length) {
    return publish_for_active_run(JEBOL_BRIDGE_RESULT, bytes, length);
}

int32_t jebol_bridge_error(const void *bytes, int32_t length) {
    return publish_for_active_run(JEBOL_BRIDGE_ERROR, bytes, length);
}

int32_t jebol_bridge_draw(const void *bytes, int32_t length) {
    return publish_for_active_run(JEBOL_BRIDGE_DRAW, bytes, length);
}

int32_t jebol_bridge_to_editor(const void *bytes, int32_t length) {
    return publish_for_active_run(JEBOL_BRIDGE_TO_EDITOR, bytes, length);
}

int32_t jebol_bridge_place(const void *bytes, int32_t length) {
    return publish_for_active_run(JEBOL_BRIDGE_PLACE, bytes, length);
}

int32_t jebol_bridge_typing(int32_t wanted) {
    static const char *const typing[] = {"release", "take", "password"};
    if (wanted < 0 || wanted > 2) return 0;
    return publish_for_active_run(JEBOL_BRIDGE_TYPING, typing[wanted], (int32_t) strlen(typing[wanted]));
}

int32_t jebol_bridge_copy_viewport(void *size) {
    if (!on_runtime_thread() || size == NULL) return 0;
    pthread_mutex_lock(&engine.mutex);
    int32_t reported[2] = {engine.viewport_wide, engine.viewport_high};
    int32_t reports = engine.viewport_reports;
    pthread_mutex_unlock(&engine.mutex);
    memcpy(size, reported, sizeof reported);
    return reports;
}

int32_t jebol_bridge_take_input(void *out, int32_t capacity) {
    if (!on_runtime_thread() || out == NULL || capacity < (int32_t) INPUT_LONGEST) return -1;
    pthread_mutex_lock(&engine.mutex);
    int32_t length = 0;
    jebol_message *message;
    while (length == 0 && (message = jebol_mailbox_try_take(engine.inputs)) != NULL) {
        if (message->run_id == engine.active_run && !jebol_bridge_should_stop()) {
            memcpy(out, message->bytes, message->length);
            length = (int32_t) message->length;
        }
        jebol_message_release(message);
    }
    pthread_mutex_unlock(&engine.mutex);
    return length;
}

int32_t jebol_bridge_paint_offscreen(const void *drawing, int32_t length, int32_t wide, int32_t high, void *rgba) {
    if (!on_runtime_thread() || drawing == NULL || rgba == NULL || length <= 0
            || wide <= 0 || high <= 0 || wide > VIEWPORT_LARGEST || high > VIEWPORT_LARGEST) return 0;
    pthread_mutex_lock(&engine.mutex);
    jebol_offscreen_painter painter = engine.painter;
    void *context = engine.painter_context;
    pthread_mutex_unlock(&engine.mutex);
    if (painter == NULL) return 0;
    return painter(context, drawing, (size_t) length, wide, high, rgba) != 0;
}

static void discard_coded(void) {
    free(engine.coded);
    engine.coded = NULL;
    engine.coded_length = 0;
}

static int32_t hold_coded(uint8_t *bytes, size_t length) {
    discard_coded();
    if (bytes == NULL || length == 0 || length > INT32_MAX) {
        free(bytes);
        return -1;
    }
    engine.coded = bytes;
    engine.coded_length = length;
    return (int32_t) length;
}

int32_t jebol_bridge_has_image_codec(void) {
    pthread_mutex_lock(&engine.mutex);
    int32_t has = engine.decoder != NULL && engine.encoder != NULL;
    pthread_mutex_unlock(&engine.mutex);
    return has;
}

int32_t jebol_bridge_decode_image(const void *encoded, int32_t length, int32_t frame, void *size) {
    if (!on_runtime_thread() || encoded == NULL || size == NULL || length <= 0) return 0;
    pthread_mutex_lock(&engine.mutex);
    jebol_image_decoder decoder = engine.decoder;
    void *context = engine.codec_context;
    pthread_mutex_unlock(&engine.mutex);
    if (decoder == NULL) return 0;
    int32_t wide = 0;
    int32_t high = 0;
    uint8_t *rgba = NULL;
    if (!decoder(context, encoded, (size_t) length, frame, &wide, &high, &rgba)) {
        free(rgba);
        return 0;
    }
    if (wide <= 0 || high <= 0 || (int64_t) wide * high > INT32_MAX / 4) {
        free(rgba);
        return 0;
    }
    if (hold_coded(rgba, (size_t) wide * (size_t) high * 4) < 0) return 0;
    int32_t *dimensions = size;
    dimensions[0] = wide;
    dimensions[1] = high;
    return 1;
}

int32_t jebol_bridge_encode_image(const void *rgba, int32_t wide, int32_t high, const void *type, int32_t type_length) {
    if (!on_runtime_thread() || rgba == NULL || type == NULL || wide <= 0 || high <= 0
            || type_length <= 0 || type_length > 15) return -1;
    pthread_mutex_lock(&engine.mutex);
    jebol_image_encoder encoder = engine.encoder;
    void *context = engine.codec_context;
    pthread_mutex_unlock(&engine.mutex);
    if (encoder == NULL) return -1;
    char named[16];
    memcpy(named, type, (size_t) type_length);
    named[type_length] = '\0';
    uint8_t *encoded = NULL;
    size_t length = 0;
    if (!encoder(context, rgba, wide, high, named, &encoded, &length)) {
        free(encoded);
        return -1;
    }
    return hold_coded(encoded, length);
}

int32_t jebol_bridge_take_coded(void *out, int32_t capacity) {
    if (!on_runtime_thread() || out == NULL || engine.coded == NULL
            || capacity < 0 || (size_t) capacity != engine.coded_length) {
        if (on_runtime_thread()) discard_coded();
        return 0;
    }
    memcpy(out, engine.coded, engine.coded_length);
    discard_coded();
    return 1;
}

int32_t jebol_bridge_ascii_host_name(const void *name, int32_t length, void *ascii, int32_t capacity) {
    if (name == NULL || ascii == NULL || length <= 0 || capacity <= 0) return -1;
    pthread_mutex_lock(&engine.mutex);
    jebol_host_name_converter converter = engine.converter;
    void *context = engine.converter_context;
    pthread_mutex_unlock(&engine.mutex);
    if (converter == NULL) return -1;
    int32_t written = converter(context, name, (size_t) length, ascii, (size_t) capacity);
    return written > 0 && written <= capacity ? written : -1;
}

int32_t jebol_bridge_ask(int32_t kind, const void *bytes, int32_t length) {
    if (!on_runtime_thread() || kind <= 0 || length < 0 || (length != 0 && bytes == NULL)) return -1;
    size_t whole = (size_t) length + 8;
    uint8_t *question = malloc(whole);
    if (question == NULL) return -1;
    pthread_mutex_lock(&engine.mutex);
    uint64_t run = engine.active_run;
    uint32_t number = 0;
    if (run != 0 && !engine.stopping) {
        jebol_message_release(engine.answer);
        engine.answer = NULL;
        jebol_message *stale;
        while ((stale = jebol_mailbox_try_take(engine.answers)) != NULL) jebol_message_release(stale);
        engine.last_question = engine.last_question == INT32_MAX ? 1 : engine.last_question + 1;
        number = engine.last_question;
        engine.asked_question = number;
    }
    pthread_mutex_unlock(&engine.mutex);
    if (number == 0) {
        free(question);
        return -1;
    }
    uint32_t asked_kind = (uint32_t) kind;
    memcpy(question, &number, 4);
    memcpy(question + 4, &asked_kind, 4);
    if (length != 0) memcpy(question + 8, bytes, (size_t) length);
    int32_t published = publish(run, JEBOL_BRIDGE_QUESTION, question, whole);
    free(question);
    if (published < 0) {
        jebol_bridge_withdraw_question();
        return -1;
    }
    return (int32_t) number;
}

int32_t jebol_bridge_answer_length(int32_t question) {
    if (!on_runtime_thread() || question <= 0) return -1;
    pthread_mutex_lock(&engine.mutex);
    while (engine.answer == NULL && (engine.answer = jebol_mailbox_try_take(engine.answers)) != NULL) {
        if (engine.answer->kind != (uint32_t) question || engine.answer->run_id != engine.active_run) {
            jebol_message_release(engine.answer);
            engine.answer = NULL;
        }
    }
    int32_t length = engine.answer == NULL || engine.answer->length > INT32_MAX ? -1 : (int32_t) engine.answer->length;
    pthread_mutex_unlock(&engine.mutex);
    return length;
}

int32_t jebol_bridge_take_answer(void *out, int32_t capacity) {
    if (!on_runtime_thread() || capacity < 0) return -1;
    pthread_mutex_lock(&engine.mutex);
    int32_t length = -1;
    if (engine.answer != NULL && engine.answer->length <= (size_t) capacity
            && (engine.answer->length == 0 || out != NULL)) {
        length = (int32_t) engine.answer->length;
        if (length != 0) memcpy(out, engine.answer->bytes, engine.answer->length);
        jebol_message_release(engine.answer);
        engine.answer = NULL;
    }
    pthread_mutex_unlock(&engine.mutex);
    return length;
}

void jebol_bridge_withdraw_question(void) {
    pthread_mutex_lock(&engine.mutex);
    engine.asked_question = 0;
    pthread_mutex_unlock(&engine.mutex);
}

int32_t jebol_bridge_next_firing(void *name, int32_t capacity, int32_t *kind) {
    if (!on_runtime_thread() || capacity < 0 || kind == NULL) return -1;
    jebol_message *message = jebol_mailbox_try_take(engine.firings);
    if (message == NULL) return -1;
    int32_t length = -1;
    if (message->length <= (size_t) capacity && (message->length == 0 || name != NULL)) {
        length = (int32_t) message->length;
        if (length != 0) memcpy(name, message->bytes, message->length);
        *kind = (int32_t) message->kind;
    }
    jebol_message_release(message);
    return length;
}

int32_t jebol_bridge_frame_length(int32_t *shape) {
    if (!on_runtime_thread() || shape == NULL) return -1;
    pthread_mutex_lock(&engine.mutex);
    int32_t length = engine.frame == NULL ? -1 : (int32_t) engine.frame_length;
    if (length >= 0) {
        shape[0] = engine.frame_stream;
        shape[1] = engine.frame_wide;
        shape[2] = engine.frame_high;
    }
    pthread_mutex_unlock(&engine.mutex);
    return length;
}

int32_t jebol_bridge_take_frame(void *pixels, int32_t capacity, int32_t *shape) {
    if (!on_runtime_thread() || pixels == NULL || capacity < 0 || shape == NULL) return -1;
    pthread_mutex_lock(&engine.mutex);
    int32_t length = -1;
    if (engine.frame != NULL && engine.frame_length == (size_t) capacity) {
        memcpy(pixels, engine.frame, engine.frame_length);
        length = capacity;
        shape[0] = engine.frame_stream;
        shape[1] = engine.frame_wide;
        shape[2] = engine.frame_high;
        drop_frame();
    }
    pthread_mutex_unlock(&engine.mutex);
    return length;
}

void jebol_bridge_firings_handled(void) {
    publish(0, JEBOL_BRIDGE_FIRINGS_HANDLED, NULL, 0);
}

static const jebol_wake_scheduler *wake_scheduler(void **context) {
    pthread_mutex_lock(&engine.mutex);
    const jebol_wake_scheduler *scheduler = engine.scheduler;
    *context = engine.scheduler_context;
    pthread_mutex_unlock(&engine.mutex);
    return on_runtime_thread() ? scheduler : NULL;
}

int32_t jebol_bridge_can_wake(void) {
    void *context;
    return wake_scheduler(&context) != NULL;
}

void jebol_bridge_wake_at(const int32_t *moment) {
    void *context;
    const jebol_wake_scheduler *scheduler = wake_scheduler(&context);
    if (scheduler != NULL && moment != NULL) scheduler->wake_at(context, moment);
}

void jebol_bridge_stop_waking(void) {
    void *context;
    const jebol_wake_scheduler *scheduler = wake_scheduler(&context);
    if (scheduler != NULL) scheduler->stop_waking(context);
}

int32_t jebol_bridge_schedule_notification(const void *name, int32_t length, const int32_t *moment, int32_t repeat) {
    void *context;
    const jebol_wake_scheduler *scheduler = wake_scheduler(&context);
    return scheduler != NULL && name != NULL && length > 0 && moment != NULL
        && scheduler->schedule_notification(context, name, (size_t) length, moment, repeat) != 0;
}

void jebol_bridge_cancel_notification(const void *name, int32_t length) {
    void *context;
    const jebol_wake_scheduler *scheduler = wake_scheduler(&context);
    if (scheduler != NULL && name != NULL && length > 0) {
        scheduler->cancel_notification(context, name, (size_t) length);
    }
}

int32_t jebol_bridge_keep_running(const void *purpose, int32_t length) {
    void *context;
    const jebol_wake_scheduler *scheduler = wake_scheduler(&context);
    if (scheduler == NULL || purpose == NULL || length < 0) return 0;
    return scheduler->keep_running(context, purpose, (size_t) length) != 0;
}

void jebol_bridge_stop_keeping_running(void) {
    void *context;
    const jebol_wake_scheduler *scheduler = wake_scheduler(&context);
    if (scheduler != NULL) scheduler->stop_keeping_running(context);
}

void jebol_bridge_finish(const void *conclusion, int32_t length) {
    if (!on_runtime_thread() || length < 0) return;
    pthread_mutex_lock(&engine.mutex);
    uint64_t run = engine.active_run;
    if (run == 0) {
        pthread_mutex_unlock(&engine.mutex);
        return;
    }
    if (jebol_bridge_should_stop()) {
        conclusion = "CANCELLED";
        length = 9;
    }
    if (engine.debugged_run == run) engine.debugged_run = 0;
    engine.active_run = 0;
    release_told();
    jebol_message_release(engine.source);
    engine.source = NULL;
    discard_events();
    atomic_store_explicit(&stop_requested, 0, memory_order_release);
    pthread_mutex_unlock(&engine.mutex);
    publish(run, JEBOL_BRIDGE_FINISHED, conclusion, (size_t) length);
}

void jebol_bridge_event_processed(int32_t kind) {
    if (kind == JEBOL_EVENT_MEMORY_WARNING) publish_for_active_run(JEBOL_BRIDGE_EVENT, "memory-warning", 14);
}
