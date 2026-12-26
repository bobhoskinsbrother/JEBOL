package dev.jebol.ios;

import dev.jebol.domain.host.CameraFrame;
import dev.jebol.domain.host.FrameSize;
import org.teavm.interop.Address;
import org.teavm.interop.Import;
import org.teavm.interop.c.Include;

import java.nio.charset.StandardCharsets;
import java.util.Optional;

final class NativeBridge {

    static final int ESCAPE = 1;
    static final int MEMORY_WARNING = 2;
    static final int FIRINGS_ARRIVED = -3;
    private static final int FIRING_ALARM = 2;
    private static final int FIRING_NOTIFICATION_CLICKED = 3;
    private static final int FIRING_NOTIFICATION_DISMISSED = 4;
    private static final int FIRING_LOCATION_MOVED = 5;
    private static final int FIRING_LOCATION_LOST = 6;
    private static final int FIRING_CAMERA_LOST = 7;
    private static final int FIRING_MIDI_ARRIVED = 8;
    private static final byte[] INPUT = new byte[4096];

    private NativeBridge() {
    }

    static String root() {
        byte[] bytes = new byte[4096];
        int length = copyRoot(Address.ofData(bytes), bytes.length);
        if (length < 0) {
            throw new IllegalStateException("cannot copy the native filesystem root");
        }
        return new String(bytes, 0, length, StandardCharsets.UTF_8);
    }

    static Optional<String> carried() {
        byte[] bytes = new byte[3 * 4096 + 2];
        int length = copyCarried(Address.ofData(bytes), bytes.length);
        if (length < 0) {
            throw new IllegalStateException("cannot copy the carried app's description");
        }
        return length == 0 ? Optional.empty() : Optional.of(new String(bytes, 0, length, StandardCharsets.UTF_8));
    }

    static String source(int length) {
        byte[] bytes = new byte[length];
        if (copySource(Address.ofData(bytes), length) != length) {
            throw new IllegalStateException("cannot copy the native script");
        }
        return new String(bytes, StandardCharsets.UTF_8);
    }

    static String resumePlace() {
        byte[] bytes = new byte[INPUT.length];
        int length = copyPlace(Address.ofData(bytes), bytes.length);
        if (length < 0) {
            throw new IllegalStateException("cannot copy the place the script resumes at");
        }
        return new String(bytes, 0, length, StandardCharsets.UTF_8);
    }

    static void place(String address) {
        byte[] bytes = address.getBytes(StandardCharsets.UTF_8);
        requireCopied(place(Address.ofData(bytes), bytes.length), bytes.length);
    }

    static Optional<String> debugged() {
        byte[] bytes = new byte[INPUT.length];
        int length = copyDebugged(Address.ofData(bytes), bytes.length);
        if (length < 0) {
            throw new IllegalStateException("cannot copy the debugged app's description");
        }
        return length == 0 ? Optional.empty() : Optional.of(new String(bytes, 0, length, StandardCharsets.UTF_8));
    }

    static boolean wasDebuggerTold() {
        return toldLength() >= 0;
    }

    static Optional<String> takeTold() {
        int length = toldLength();
        if (length < 0) {
            return Optional.empty();
        }
        byte[] message = new byte[length];
        if (takeTold(Address.ofData(message), length) != length) {
            throw new IllegalStateException("cannot copy the editor's message");
        }
        return Optional.of(new String(message, StandardCharsets.UTF_8));
    }

    static void sendToEditor(String message) {
        byte[] bytes = message.getBytes(StandardCharsets.UTF_8);
        requireCopied(toEditor(Address.ofData(bytes), bytes.length), bytes.length);
    }

    static void print(String text) {
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        requireCopied(print(Address.ofData(bytes), bytes.length), bytes.length);
    }

    static void result(String text) {
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        requireCopied(result(Address.ofData(bytes), bytes.length), bytes.length);
    }

    static void error(String text) {
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        requireCopied(error(Address.ofData(bytes), bytes.length), bytes.length);
    }

    static void draw(String picture) {
        byte[] bytes = picture.getBytes(StandardCharsets.UTF_8);
        if (draw(Address.ofData(bytes), bytes.length) != bytes.length) {
            throw new IllegalStateException("the picture is " + bytes.length
                    + " bytes, more than the native bridge carries");
        }
    }

    static int viewport(int[] size) {
        return copyViewport(Address.ofData(size));
    }

    static boolean paintOffscreen(String drawing, int wide, int high, byte[] rgba) {
        byte[] bytes = drawing.getBytes(StandardCharsets.UTF_8);
        return paintOffscreen(Address.ofData(bytes), bytes.length, wide, high, Address.ofData(rgba)) != 0;
    }

    static String takeInput() {
        int length = takeInput(Address.ofData(INPUT), INPUT.length);
        return length <= 0 ? null : new String(INPUT, 0, length, StandardCharsets.UTF_8);
    }

    static void finish(String conclusion) {
        byte[] bytes = conclusion.getBytes(StandardCharsets.UTF_8);
        finish(Address.ofData(bytes), bytes.length);
    }

    private static void requireCopied(int copied, int length) {
        if (copied != length) {
            throw new IllegalStateException("the native receiver refused the message");
        }
    }

    @Import(name = "jebol_bridge_next_length")
    @Include("jebol_engine.h")
    static native int nextLength();

    @Import(name = "jebol_bridge_copy_source")
    @Include("jebol_engine.h")
    private static native int copySource(Address target, int capacity);

    @Import(name = "jebol_bridge_copy_place")
    @Include("jebol_engine.h")
    private static native int copyPlace(Address target, int capacity);

    @Import(name = "jebol_bridge_place")
    @Include("jebol_engine.h")
    private static native int place(Address bytes, int length);

    @Import(name = "jebol_bridge_copy_root")
    @Include("jebol_engine.h")
    private static native int copyRoot(Address target, int capacity);

    @Import(name = "jebol_bridge_copy_carried")
    @Include("jebol_engine.h")
    private static native int copyCarried(Address target, int capacity);

    @Import(name = "jebol_bridge_copy_debugged")
    @Include("jebol_engine.h")
    private static native int copyDebugged(Address target, int capacity);

    @Import(name = "jebol_bridge_told_length")
    @Include("jebol_engine.h")
    private static native int toldLength();

    @Import(name = "jebol_bridge_take_told")
    @Include("jebol_engine.h")
    private static native int takeTold(Address target, int capacity);

    @Import(name = "jebol_bridge_to_editor")
    @Include("jebol_engine.h")
    private static native int toEditor(Address bytes, int length);

    @Import(name = "jebol_bridge_should_stop")
    @Include("jebol_engine.h")
    static native boolean shouldStop();

    @Import(name = "jebol_bridge_take_memory_warning")
    @Include("jebol_engine.h")
    static native boolean takeMemoryWarning();

    @Import(name = "jebol_bridge_pause")
    @Include("jebol_engine.h")
    static native boolean pause(int milliseconds);

    @Import(name = "jebol_bridge_wake")
    @Include("jebol_engine.h")
    static native void wake();

    @Import(name = "jebol_bridge_next_event")
    @Include("jebol_engine.h")
    static native int nextEvent();

    @Import(name = "jebol_bridge_ready")
    @Include("jebol_engine.h")
    static native void ready();

    @Import(name = "jebol_bridge_print")
    @Include("jebol_engine.h")
    private static native int print(Address bytes, int length);

    @Import(name = "jebol_bridge_result")
    @Include("jebol_engine.h")
    private static native int result(Address bytes, int length);

    @Import(name = "jebol_bridge_error")
    @Include("jebol_engine.h")
    private static native int error(Address bytes, int length);

    @Import(name = "jebol_bridge_draw")
    @Include("jebol_engine.h")
    private static native int draw(Address bytes, int length);

    @Import(name = "jebol_bridge_copy_viewport")
    @Include("jebol_engine.h")
    private static native int copyViewport(Address size);

    @Import(name = "jebol_bridge_typing")
    @Include("jebol_engine.h")
    static native int typing(int wanted);

    @Import(name = "jebol_bridge_paint_offscreen")
    @Include("jebol_engine.h")
    private static native int paintOffscreen(Address drawing, int length, int wide, int high, Address rgba);

    @Import(name = "jebol_bridge_take_input")
    @Include("jebol_engine.h")
    private static native int takeInput(Address target, int capacity);

    @Import(name = "jebol_bridge_finish")
    @Include("jebol_engine.h")
    private static native void finish(Address bytes, int length);

    @Import(name = "jebol_bridge_event_processed")
    @Include("jebol_engine.h")
    static native void eventProcessed(int kind);

    record Arrival(int kind, String name) {

        boolean isAlarm() {
            return kind == FIRING_ALARM;
        }

        boolean isNotificationClicked() {
            return kind == FIRING_NOTIFICATION_CLICKED;
        }

        boolean isNotificationDismissed() {
            return kind == FIRING_NOTIFICATION_DISMISSED;
        }

        boolean isLocationMoved() {
            return kind == FIRING_LOCATION_MOVED;
        }

        boolean isLocationLost() {
            return kind == FIRING_LOCATION_LOST;
        }

        boolean isCameraLost() {
            return kind == FIRING_CAMERA_LOST;
        }

        boolean isMidiArrived() {
            return kind == FIRING_MIDI_ARRIVED;
        }
    }

    static int ask(int kind, byte[] question) {
        return ask(kind, Address.ofData(question), question.length);
    }

    static byte[] takeAnswer(int length) {
        byte[] answer = new byte[length];
        if (takeAnswer(Address.ofData(answer), length) != length) {
            throw new IllegalStateException("cannot copy the native answer");
        }
        return answer;
    }

    @Import(name = "jebol_bridge_ask")
    @Include("jebol_engine.h")
    private static native int ask(int kind, Address question, int length);

    @Import(name = "jebol_bridge_answer_length")
    @Include("jebol_engine.h")
    static native int answerLength(int question);

    @Import(name = "jebol_bridge_take_answer")
    @Include("jebol_engine.h")
    private static native int takeAnswer(Address answer, int capacity);

    @Import(name = "jebol_bridge_withdraw_question")
    @Include("jebol_engine.h")
    static native void withdrawQuestion();

    static Optional<Arrival> nextFiring() {
        byte[] name = new byte[INPUT.length];
        int[] kind = new int[1];
        int length = nextFiring(Address.ofData(name), name.length, Address.ofData(kind));
        if (length < 0) {
            return Optional.empty();
        }
        return Optional.of(new Arrival(kind[0], new String(name, 0, length, StandardCharsets.UTF_8)));
    }

    record Filmed(int stream, CameraFrame frame) {
    }

    static Optional<Filmed> takeFrame() {
        int[] shape = new int[3];
        for (int length; (length = frameLength(Address.ofData(shape))) >= 0;) {
            byte[] pixels = new byte[length];
            if (takeFrame(Address.ofData(pixels), length, Address.ofData(shape)) == length) {
                return Optional.of(new Filmed(shape[0], new CameraFrame(new FrameSize(shape[1], shape[2]), pixels)));
            }
        }
        return Optional.empty();
    }

    @Import(name = "jebol_bridge_frame_length")
    @Include("jebol_engine.h")
    private static native int frameLength(Address shape);

    @Import(name = "jebol_bridge_take_frame")
    @Include("jebol_engine.h")
    private static native int takeFrame(Address pixels, int capacity, Address shape);

    static void wakeAt(int[] moment) {
        wakeAt(Address.ofData(moment));
    }

    static boolean scheduleNotification(String name, int[] moment, int repeat) {
        byte[] bytes = name.getBytes(StandardCharsets.UTF_8);
        return scheduleNotification(Address.ofData(bytes), bytes.length, Address.ofData(moment), repeat) != 0;
    }

    static void cancelNotification(String name) {
        byte[] bytes = name.getBytes(StandardCharsets.UTF_8);
        cancelNotification(Address.ofData(bytes), bytes.length);
    }

    static boolean keepRunning(String purpose) {
        byte[] bytes = purpose.getBytes(StandardCharsets.UTF_8);
        return keepRunning(Address.ofData(bytes), bytes.length) != 0;
    }

    @Import(name = "jebol_bridge_next_firing")
    @Include("jebol_engine.h")
    private static native int nextFiring(Address name, int capacity, Address kind);

    @Import(name = "jebol_bridge_firings_handled")
    @Include("jebol_engine.h")
    static native void reportFiringsHandled();

    @Import(name = "jebol_bridge_can_wake")
    @Include("jebol_engine.h")
    static native boolean canWake();

    @Import(name = "jebol_bridge_wake_at")
    @Include("jebol_engine.h")
    private static native void wakeAt(Address moment);

    @Import(name = "jebol_bridge_stop_waking")
    @Include("jebol_engine.h")
    static native void stopWaking();

    @Import(name = "jebol_bridge_schedule_notification")
    @Include("jebol_engine.h")
    private static native int scheduleNotification(Address name, int length, Address moment, int repeat);

    @Import(name = "jebol_bridge_cancel_notification")
    @Include("jebol_engine.h")
    private static native void cancelNotification(Address name, int length);

    @Import(name = "jebol_bridge_keep_running")
    @Include("jebol_engine.h")
    private static native int keepRunning(Address purpose, int length);

    @Import(name = "jebol_bridge_stop_keeping_running")
    @Include("jebol_engine.h")
    static native void stopKeepingRunning();
}
