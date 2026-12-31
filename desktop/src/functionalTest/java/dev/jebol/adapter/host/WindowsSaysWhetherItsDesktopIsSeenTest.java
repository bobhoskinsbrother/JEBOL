package dev.jebol.adapter.host;

import dev.jebol.testing.RunsOn;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.SymbolLookup;
import java.lang.foreign.ValueLayout;
import java.lang.invoke.MethodHandle;

import static dev.jebol.testing.TestTarget.DESKTOP_WINDOWS;
import static org.assertj.core.api.Assertions.assertThat;

@SuppressWarnings("restricted")
@RunsOn(value = DESKTOP_WINDOWS, because = "it asks Windows for the window station of a process")
class WindowsSaysWhetherItsDesktopIsSeenTest {

    private static final int MAY_DO_EVERYTHING = 0x37F;
    private static final int DONE = 1;

    @Test
    @DisplayName("windows can be shown in a signed-in session, and not in a station nobody sees, such as SSH's or a service's")
    void tellsAStationThatIsSeenFromOneThatIsNot() throws Throwable {
        try (Arena arena = Arena.ofConfined()) {
            MethodHandle current = user32(arena, "GetProcessWindowStation", FunctionDescriptor.of(ValueLayout.ADDRESS));
            MethodHandle create = user32(arena, "CreateWindowStationW", FunctionDescriptor.of(ValueLayout.ADDRESS,
                    ValueLayout.ADDRESS, ValueLayout.JAVA_INT, ValueLayout.JAVA_INT, ValueLayout.ADDRESS));
            MethodHandle enter = user32(arena, "SetProcessWindowStation",
                    FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS));
            MethodHandle close = user32(arena, "CloseWindowStation",
                    FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS));
            MemorySegment signedIn = (MemorySegment) current.invokeExact();
            MemorySegment unseen = (MemorySegment) create.invokeExact(MemorySegment.NULL, 0, MAY_DO_EVERYTHING,
                    MemorySegment.NULL);
            assertThat(unseen).isNotEqualTo(MemorySegment.NULL);

            assertThat(WindowsDesktop.isReachable()).isTrue();
            assertThat((int) enter.invokeExact(unseen)).isEqualTo(DONE);
            try {
                assertThat(WindowsDesktop.isReachable()).isFalse();
            } finally {
                assertThat((int) enter.invokeExact(signedIn)).isEqualTo(DONE);
                assertThat((int) close.invokeExact(unseen)).isEqualTo(DONE);
            }
            assertThat(WindowsDesktop.isReachable()).isTrue();
        }
    }

    private static MethodHandle user32(Arena arena, String name, FunctionDescriptor shape) {
        return Linker.nativeLinker().downcallHandle(
                SymbolLookup.libraryLookup("user32", arena).find(name).orElseThrow(), shape);
    }
}
