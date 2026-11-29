package org.jebol.adapter.host;

import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.SymbolLookup;
import java.lang.foreign.ValueLayout;
import java.lang.invoke.MethodHandle;

@SuppressWarnings("restricted")
final class MacWindowServer {

    private static final String CORE_GRAPHICS = "/System/Library/Frameworks/CoreGraphics.framework/CoreGraphics";
    private static final String CORE_FOUNDATION = "/System/Library/Frameworks/CoreFoundation.framework/CoreFoundation";

    private MacWindowServer() {
    }

    static boolean isReachable() {
        Arena forever = Arena.global();
        Linker linker = Linker.nativeLinker();
        try {
            MethodHandle session = linker.downcallHandle(
                    SymbolLookup.libraryLookup(CORE_GRAPHICS, forever).find("CGSessionCopyCurrentDictionary").orElseThrow(),
                    FunctionDescriptor.of(ValueLayout.ADDRESS));
            MemorySegment found = (MemorySegment) session.invokeExact();
            if (found.equals(MemorySegment.NULL)) {
                return false;
            }
            MethodHandle release = linker.downcallHandle(
                    SymbolLookup.libraryLookup(CORE_FOUNDATION, forever).find("CFRelease").orElseThrow(),
                    FunctionDescriptor.ofVoid(ValueLayout.ADDRESS));
            release.invokeExact(found);
            return true;
        } catch (Throwable unanswered) {
            return true;
        }
    }
}
