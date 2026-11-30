package org.jebol.adapter.host;

import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.SymbolLookup;
import java.lang.foreign.ValueLayout;
import java.lang.invoke.MethodHandle;

@SuppressWarnings("restricted")
public final class MacWindowServer {

    private static final String SECURITY = "/System/Library/Frameworks/Security.framework/Security";
    private static final int CALLER_SECURITY_SESSION = -1;
    private static final int SESSION_HAS_GRAPHIC_ACCESS = 0x10;
    private static final int NO_ERROR = 0;

    private MacWindowServer() {
    }

    public static boolean isReachable() {
        try (Arena arena = Arena.ofConfined()) {
            MethodHandle sessionInfo = Linker.nativeLinker().downcallHandle(
                    SymbolLookup.libraryLookup(SECURITY, arena).find("SessionGetInfo").orElseThrow(),
                    FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.JAVA_INT, ValueLayout.ADDRESS,
                            ValueLayout.ADDRESS));
            MemorySegment session = arena.allocate(ValueLayout.JAVA_INT);
            MemorySegment attributes = arena.allocate(ValueLayout.JAVA_INT);
            int status = (int) sessionInfo.invokeExact(CALLER_SECURITY_SESSION, session, attributes);
            return status != NO_ERROR || (attributes.get(ValueLayout.JAVA_INT, 0) & SESSION_HAS_GRAPHIC_ACCESS) != 0;
        } catch (Throwable unanswered) {
            return true;
        }
    }
}
