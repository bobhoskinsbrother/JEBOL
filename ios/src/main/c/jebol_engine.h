#pragma once

#include <stddef.h>
#include <stdint.h>

typedef enum {
    JEBOL_BRIDGE_READY = 1,
    JEBOL_BRIDGE_OUTPUT = 2,
    JEBOL_BRIDGE_RESULT = 3,
    JEBOL_BRIDGE_FINISHED = 4,
    JEBOL_BRIDGE_ERROR = 5,
    JEBOL_BRIDGE_EVENT = 6,
    JEBOL_BRIDGE_STOPPED = 7,
    JEBOL_BRIDGE_DRAW = 8,
    JEBOL_BRIDGE_TYPING = 9,
    JEBOL_BRIDGE_FIRINGS_HANDLED = 10,
    JEBOL_BRIDGE_QUESTION = 11,
    JEBOL_BRIDGE_PLACE = 12,
    JEBOL_BRIDGE_TO_EDITOR = 13
} jebol_bridge_kind;

typedef enum {
    JEBOL_QUESTION_CLIPBOARD_READ = 1,
    JEBOL_QUESTION_CLIPBOARD_WRITE = 2,
    JEBOL_QUESTION_BROWSE = 3,
    JEBOL_QUESTION_PASSWORD = 4,
    JEBOL_QUESTION_COLOUR = 5,
    JEBOL_QUESTION_FILES = 6,
    JEBOL_QUESTION_FOLDER = 7,
    JEBOL_QUESTION_NOTIFY = 8,
    JEBOL_QUESTION_TAKE_BACK_NOTIFICATION = 9,
    JEBOL_QUESTION_LOCATION_READ = 10,
    JEBOL_QUESTION_LOCATION_WATCH = 11,
    JEBOL_QUESTION_LOCATION_STOP = 12,
    JEBOL_QUESTION_CAMERA_LIST = 13,
    JEBOL_QUESTION_CAMERA_OPEN = 14,
    JEBOL_QUESTION_CAMERA_STOP = 15,
    JEBOL_QUESTION_MIDI_LIST = 16,
    JEBOL_QUESTION_MIDI_OPEN = 17,
    JEBOL_QUESTION_MIDI_SEND = 18,
    JEBOL_QUESTION_MIDI_CLOSE = 19
} jebol_question_kind;

typedef enum {
    JEBOL_ANSWER_NOTHING = 0,
    JEBOL_ANSWER_GIVEN = 1,
    JEBOL_ANSWER_REFUSED = 2,
    JEBOL_ANSWER_TIMED_OUT = 3
} jebol_answer_status;

typedef enum {
    JEBOL_FIRING_WAKE = 1,
    JEBOL_FIRING_ALARM = 2,
    JEBOL_FIRING_NOTIFICATION_CLICKED = 3,
    JEBOL_FIRING_NOTIFICATION_DISMISSED = 4,
    JEBOL_FIRING_LOCATION_MOVED = 5,
    JEBOL_FIRING_LOCATION_LOST = 6,
    JEBOL_FIRING_CAMERA_LOST = 7,
    JEBOL_FIRING_MIDI_ARRIVED = 8
} jebol_firing_kind;

typedef struct {
    void (*wake_at)(void *context, const int32_t *moment);
    void (*stop_waking)(void *context);
    int32_t (*schedule_notification)(void *context, const uint8_t *name, size_t length, const int32_t *moment,
        int32_t repeat);
    void (*cancel_notification)(void *context, const uint8_t *name, size_t length);
    int32_t (*keep_running)(void *context, const uint8_t *purpose, size_t length);
    void (*stop_keeping_running)(void *context);
} jebol_wake_scheduler;

typedef enum {
    JEBOL_EVENT_ESCAPE = 1,
    JEBOL_EVENT_MEMORY_WARNING = 2
} jebol_event_kind;

typedef enum {
    JEBOL_ENGINE_STARTED,
    JEBOL_ENGINE_ALREADY_STARTED,
    JEBOL_ENGINE_INVALID_CONFIGURATION,
    JEBOL_ENGINE_NO_MEMORY,
    JEBOL_ENGINE_THREAD_FAILED
} jebol_engine_status;

typedef void (*jebol_bridge_receiver)(void *context, uint64_t run_id,
    jebol_bridge_kind kind, const uint8_t *bytes, size_t length);

typedef int32_t (*jebol_offscreen_painter)(void *context, const uint8_t *drawing, size_t length,
    int32_t wide, int32_t high, uint8_t *rgba);

typedef int32_t (*jebol_image_decoder)(void *context, const uint8_t *encoded, size_t length, int32_t frame,
    int32_t *wide, int32_t *high, uint8_t **rgba);

typedef int32_t (*jebol_image_encoder)(void *context, const uint8_t *rgba, int32_t wide, int32_t high,
    const char *type, uint8_t **encoded, size_t *length);

typedef int32_t (*jebol_host_name_converter)(void *context, const uint8_t *name, size_t length,
    uint8_t *ascii, size_t capacity);

int64_t jebol_choose_heap_limit(int64_t available, int64_t requested);
int jebol_engine_carry(const char *folder, const char *colour, const char *look);
jebol_engine_status jebol_engine_start(const char *root, int64_t requested_heap,
    size_t mailbox_limit, jebol_bridge_receiver receiver, void *context);
int jebol_engine_submit(uint64_t run_id, const void *source, size_t length);
int jebol_engine_submit_at(uint64_t run_id, const void *source, size_t length, const void *place, size_t place_length);
int jebol_engine_debug_next(const void *entry_and_folders, size_t length);
int jebol_engine_tell_debugger(uint64_t run_id, const void *message, size_t length);
int jebol_engine_stop(uint64_t run_id);
int jebol_engine_post(uint64_t run_id, jebol_event_kind kind, const void *bytes, size_t length);
int jebol_engine_memory_warning(void);
int jebol_engine_viewport(int32_t wide, int32_t high);
int jebol_engine_input(uint64_t run_id, const void *line, size_t length);
void jebol_engine_paint_offscreen_with(jebol_offscreen_painter painter, void *context);
void jebol_engine_code_images_with(jebol_image_decoder decoder, jebol_image_encoder encoder, void *context);
void jebol_engine_convert_host_names_with(jebol_host_name_converter converter, void *context);
void jebol_engine_schedule_wakes_with(const jebol_wake_scheduler *scheduler, void *context);
int jebol_engine_fire(jebol_firing_kind kind, const void *name, size_t length);
int jebol_engine_frame(int32_t stream, int32_t wide, int32_t high, const void *pixels, size_t length);
int jebol_engine_answer(uint64_t run_id, uint32_t question, const void *bytes, size_t length);
void jebol_engine_shutdown(void);
int jebol_engine_join(void);
int64_t jebol_engine_heap_limit(void);

int32_t jebol_bridge_next_length(void);
int32_t jebol_bridge_copy_source(void *out, int32_t capacity);
int32_t jebol_bridge_copy_place(void *out, int32_t capacity);
int32_t jebol_bridge_place(const void *bytes, int32_t length);
int32_t jebol_bridge_copy_root(void *out, int32_t capacity);
int32_t jebol_bridge_copy_carried(void *out, int32_t capacity);
int32_t jebol_bridge_copy_debugged(void *out, int32_t capacity);
int32_t jebol_bridge_told_length(void);
int32_t jebol_bridge_take_told(void *out, int32_t capacity);
int32_t jebol_bridge_to_editor(const void *bytes, int32_t length);
int32_t jebol_bridge_should_stop(void);
int32_t jebol_bridge_take_memory_warning(void);
int32_t jebol_bridge_pause(int32_t milliseconds);
void jebol_bridge_wake(void);
int32_t jebol_bridge_next_event(void);
void jebol_bridge_ready(void);
int32_t jebol_bridge_print(const void *bytes, int32_t length);
int32_t jebol_bridge_result(const void *bytes, int32_t length);
int32_t jebol_bridge_error(const void *bytes, int32_t length);
int32_t jebol_bridge_draw(const void *bytes, int32_t length);
int32_t jebol_bridge_typing(int32_t wanted);
int32_t jebol_bridge_copy_viewport(void *size);
int32_t jebol_bridge_take_input(void *out, int32_t capacity);
int32_t jebol_bridge_paint_offscreen(const void *drawing, int32_t length, int32_t wide, int32_t high, void *rgba);
int32_t jebol_bridge_has_image_codec(void);
int32_t jebol_bridge_decode_image(const void *encoded, int32_t length, int32_t frame, void *size);
int32_t jebol_bridge_encode_image(const void *rgba, int32_t wide, int32_t high, const void *type, int32_t type_length);
int32_t jebol_bridge_take_coded(void *out, int32_t capacity);
int32_t jebol_bridge_ascii_host_name(const void *name, int32_t length, void *ascii, int32_t capacity);
int32_t jebol_bridge_ask(int32_t kind, const void *bytes, int32_t length);
int32_t jebol_bridge_answer_length(int32_t question);
int32_t jebol_bridge_take_answer(void *out, int32_t capacity);
void jebol_bridge_withdraw_question(void);
int32_t jebol_bridge_next_firing(void *name, int32_t capacity, int32_t *kind);
int32_t jebol_bridge_frame_length(int32_t *shape);
int32_t jebol_bridge_take_frame(void *pixels, int32_t capacity, int32_t *shape);
void jebol_bridge_firings_handled(void);
int32_t jebol_bridge_can_wake(void);
void jebol_bridge_wake_at(const int32_t *moment);
void jebol_bridge_stop_waking(void);
int32_t jebol_bridge_schedule_notification(const void *name, int32_t length, const int32_t *moment, int32_t repeat);
void jebol_bridge_cancel_notification(const void *name, int32_t length);
int32_t jebol_bridge_keep_running(const void *purpose, int32_t length);
void jebol_bridge_stop_keeping_running(void);
void jebol_bridge_finish(const void *conclusion, int32_t length);
void jebol_bridge_event_processed(int32_t kind);
