package dev.jebol.adapter.host;

import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.SymbolLookup;
import java.lang.foreign.ValueLayout;
import java.lang.invoke.MethodHandle;

@SuppressWarnings("restricted")
public final class WindowsDesktop {

    private static final int STATION_FLAGS = 1;
    private static final int STATION_IS_VISIBLE = 1;
    private static final int FLAGS_BYTES = 12;
    private static final int FLAGS_OFFSET = 8;
    private static final int FAILED = 0;

    private WindowsDesktop() {
    }

    public static boolean isReachable() {
        try (Arena arena = Arena.ofConfined()) {
            SymbolLookup user32 = SymbolLookup.libraryLookup("user32", arena);
            MethodHandle ownStation = Linker.nativeLinker().downcallHandle(
                    user32.find("GetProcessWindowStation").orElseThrow(), FunctionDescriptor.of(ValueLayout.ADDRESS));
            MethodHandle describe = Linker.nativeLinker().downcallHandle(
                    user32.find("GetUserObjectInformationW").orElseThrow(),
                    FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS, ValueLayout.JAVA_INT,
                            ValueLayout.ADDRESS, ValueLayout.JAVA_INT, ValueLayout.ADDRESS));
            MemorySegment station = (MemorySegment) ownStation.invokeExact();
            MemorySegment described = arena.allocate(FLAGS_BYTES, ValueLayout.JAVA_INT.byteAlignment());
            MemorySegment needed = arena.allocate(ValueLayout.JAVA_INT);
            int answered = (int) describe.invokeExact(station, STATION_FLAGS, described, FLAGS_BYTES, needed);
            return answered == FAILED
                    || (described.get(ValueLayout.JAVA_INT, FLAGS_OFFSET) & STATION_IS_VISIBLE) != 0;
        } catch (Throwable unanswered) {
            return true;
        }
    }
}
