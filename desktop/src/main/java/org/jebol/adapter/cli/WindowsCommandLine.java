package org.jebol.adapter.cli;

import org.jebol.adapter.host.WindowsWords;

import java.io.File;
import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.SymbolLookup;
import java.lang.foreign.ValueLayout;
import java.lang.invoke.MethodHandle;
import java.nio.charset.StandardCharsets;
import java.util.List;

final class WindowsCommandLine {

    private static final char WINDOWS_SEPARATOR = '\\';
    private static final int FIRST_BEYOND_ASCII = 128;

    private WindowsCommandLine() {
    }

    static String[] asTheShellWroteThem(String[] decoded) {
        if (File.separatorChar != WINDOWS_SEPARATOR || decoded.length == 0) {
            return decoded;
        }
        try {
            return recover(decoded, readWideCommandLine());
        } catch (Throwable unreadable) {
            return decoded;
        }
    }

    static String[] recover(String[] decoded, String line) {
        List<String> whole = WindowsWords.split(line);
        if (whole.size() < decoded.length) {
            return decoded;
        }
        String[] trailing = whole.subList(whole.size() - decoded.length, whole.size()).toArray(String[]::new);
        for (int at = 0; at < trailing.length; at++) {
            if (isAscii(trailing[at]) && !trailing[at].equals(decoded[at])) {
                return decoded;
            }
        }
        return trailing;
    }

    private static boolean isAscii(String argument) {
        return argument.chars().allMatch(letter -> letter < FIRST_BEYOND_ASCII);
    }

    @SuppressWarnings("restricted")
    private static String readWideCommandLine() throws Throwable {
        try (Arena arena = Arena.ofConfined()) {
            MethodHandle getCommandLine = Linker.nativeLinker().downcallHandle(
                    SymbolLookup.libraryLookup("kernel32", arena).find("GetCommandLineW").orElseThrow(),
                    FunctionDescriptor.of(ValueLayout.ADDRESS));
            MemorySegment line = (MemorySegment) getCommandLine.invokeExact();
            return line.reinterpret(Long.MAX_VALUE).getString(0, StandardCharsets.UTF_16LE);
        }
    }
}
