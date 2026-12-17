package org.jebol.ios;

import org.teavm.interop.Address;
import org.teavm.interop.Import;
import org.teavm.interop.c.Include;

import java.nio.charset.StandardCharsets;

final class NativeBridge {

    static final int ESCAPE = 1;
    static final int MEMORY_WARNING = 2;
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

    static String source(int length) {
        byte[] bytes = new byte[length];
        if (copySource(Address.ofData(bytes), length) != length) {
            throw new IllegalStateException("cannot copy the native script");
        }
        return new String(bytes, StandardCharsets.UTF_8);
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

    @Import(name = "jebol_bridge_copy_root")
    @Include("jebol_engine.h")
    private static native int copyRoot(Address target, int capacity);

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
}
