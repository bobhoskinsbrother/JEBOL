package org.jebol.adapter.host;

import java.io.File;
import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.SymbolLookup;
import java.lang.foreign.ValueLayout;
import java.lang.invoke.MethodHandle;
import java.nio.charset.StandardCharsets;
import java.util.Optional;

@SuppressWarnings("restricted")
public final class WindowsAccount {

    private static final char WINDOWS_SEPARATOR = '\\';
    private static final int FAILED = 0;
    private static final int TOKEN_QUERY = 0x0008;
    private static final int TOKEN_USER = 1;
    private static final long CURRENT_PROCESS = -1;
    private static final int TOKEN_USER_BYTES = 256;

    private WindowsAccount() {
    }

    public static Optional<String> currentUserSid() {
        if (File.separatorChar != WINDOWS_SEPARATOR) {
            return Optional.empty();
        }
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment token = openProcessToken(arena);
            try {
                return readUserSid(arena, token);
            } finally {
                closeHandle(arena, token);
            }
        } catch (Throwable unreadable) {
            return Optional.empty();
        }
    }

    private static MemorySegment openProcessToken(Arena arena) throws Throwable {
        MethodHandle open = function(arena, "advapi32", "OpenProcessToken", FunctionDescriptor.of(ValueLayout.JAVA_INT,
                ValueLayout.ADDRESS, ValueLayout.JAVA_INT, ValueLayout.ADDRESS));
        MemorySegment answer = arena.allocate(ValueLayout.ADDRESS);
        if ((int) open.invokeExact(MemorySegment.ofAddress(CURRENT_PROCESS), TOKEN_QUERY, answer) == FAILED) {
            throw new IllegalStateException("this process's token could not be opened");
        }
        return answer.get(ValueLayout.ADDRESS, 0);
    }

    private static Optional<String> readUserSid(Arena arena, MemorySegment token) throws Throwable {
        MethodHandle information = function(arena, "advapi32", "GetTokenInformation",
                FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS, ValueLayout.JAVA_INT,
                        ValueLayout.ADDRESS, ValueLayout.JAVA_INT, ValueLayout.ADDRESS));
        MethodHandle asText = function(arena, "advapi32", "ConvertSidToStringSidW",
                FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS, ValueLayout.ADDRESS));
        MethodHandle free = function(arena, "kernel32", "LocalFree",
                FunctionDescriptor.of(ValueLayout.ADDRESS, ValueLayout.ADDRESS));
        MemorySegment tokenUser = arena.allocate(TOKEN_USER_BYTES, ValueLayout.ADDRESS.byteAlignment());
        MemorySegment written = arena.allocate(ValueLayout.JAVA_INT);
        if ((int) information.invokeExact(token, TOKEN_USER, tokenUser, TOKEN_USER_BYTES, written) == FAILED) {
            return Optional.empty();
        }
        MemorySegment sid = tokenUser.get(ValueLayout.ADDRESS, 0);
        MemorySegment text = arena.allocate(ValueLayout.ADDRESS);
        if ((int) asText.invokeExact(sid, text) == FAILED) {
            return Optional.empty();
        }
        MemorySegment wide = text.get(ValueLayout.ADDRESS, 0);
        String sidText = wide.reinterpret(Long.MAX_VALUE).getString(0, StandardCharsets.UTF_16LE);
        MemorySegment ignoredFreed = (MemorySegment) free.invokeExact(wide);
        return Optional.of(sidText);
    }

    private static void closeHandle(Arena arena, MemorySegment handle) throws Throwable {
        MethodHandle close = function(arena, "kernel32", "CloseHandle",
                FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS));
        int ignoredClosed = (int) close.invokeExact(handle);
    }

    private static MethodHandle function(Arena arena, String library, String name, FunctionDescriptor shape) {
        SymbolLookup found = SymbolLookup.libraryLookup(library, arena);
        return Linker.nativeLinker().downcallHandle(found.find(name).orElseThrow(), shape);
    }
}
