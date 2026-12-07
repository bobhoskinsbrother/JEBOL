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
final class WindowsRegistry {

    private static final char WINDOWS_SEPARATOR = '\\';
    private static final long HKEY_CURRENT_USER = 0x80000001;
    private static final long HKEY_LOCAL_MACHINE = 0x80000002;
    private static final int ERROR_SUCCESS = 0;
    private static final int ERROR_FILE_NOT_FOUND = 2;
    private static final int REG_OPTION_NON_VOLATILE = 0;
    private static final int KEY_READ = 0x20019;
    private static final int KEY_WRITE = 0x20006;
    private static final int REG_SZ = 1;
    private static final int RRF_RT_REG_SZ = 0x2;
    private static final int RRF_RT_REG_DWORD = 0x18;
    private static final int WIDE_CHARACTER_BYTES = 2;

    private WindowsRegistry() {
    }

    static boolean isWindows() {
        return File.separatorChar == WINDOWS_SEPARATOR;
    }

    static boolean write(RegistryValue value) {
        if (!isWindows()) {
            return false;
        }
        try (Arena arena = Arena.ofConfined()) {
            MethodHandle create = function(arena, "RegCreateKeyExW", FunctionDescriptor.of(ValueLayout.JAVA_INT,
                    ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.JAVA_INT, ValueLayout.ADDRESS,
                    ValueLayout.JAVA_INT, ValueLayout.JAVA_INT, ValueLayout.ADDRESS, ValueLayout.ADDRESS,
                    ValueLayout.ADDRESS));
            MethodHandle set = function(arena, "RegSetValueExW", FunctionDescriptor.of(ValueLayout.JAVA_INT,
                    ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.JAVA_INT, ValueLayout.JAVA_INT,
                    ValueLayout.ADDRESS, ValueLayout.JAVA_INT));
            MemorySegment opened = arena.allocate(ValueLayout.ADDRESS);
            int created = (int) create.invokeExact(currentUser(), wide(arena, value.key()), 0, MemorySegment.NULL,
                    REG_OPTION_NON_VOLATILE, KEY_WRITE, MemorySegment.NULL, opened, MemorySegment.NULL);
            if (created != ERROR_SUCCESS) {
                return false;
            }
            MemorySegment key = opened.get(ValueLayout.ADDRESS, 0);
            try {
                MemorySegment data = wide(arena, value.data());
                return (int) set.invokeExact(key, wide(arena, value.name()), 0, REG_SZ, data, (int) data.byteSize())
                        == ERROR_SUCCESS;
            } finally {
                close(arena, key);
            }
        } catch (Throwable refused) {
            return false;
        }
    }

    static Optional<String> read(String key, String name) {
        return readFrom(currentUser(), key, name);
    }

    static Optional<String> readMachine(String key, String name) {
        return readFrom(MemorySegment.ofAddress(HKEY_LOCAL_MACHINE), key, name);
    }

    private static Optional<String> readFrom(MemorySegment hive, String key, String name) {
        if (!isWindows()) {
            return Optional.empty();
        }
        try (Arena arena = Arena.ofConfined()) {
            MethodHandle get = function(arena, "RegGetValueW", FunctionDescriptor.of(ValueLayout.JAVA_INT,
                    ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.JAVA_INT,
                    ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.ADDRESS));
            MemorySegment size = arena.allocate(ValueLayout.JAVA_INT);
            MemorySegment subKey = wide(arena, key);
            MemorySegment valueName = wide(arena, name);
            if ((int) get.invokeExact(hive, subKey, valueName, RRF_RT_REG_SZ, MemorySegment.NULL,
                    MemorySegment.NULL, size) != ERROR_SUCCESS) {
                return Optional.empty();
            }
            MemorySegment data = arena.allocate(size.get(ValueLayout.JAVA_INT, 0) + WIDE_CHARACTER_BYTES);
            if ((int) get.invokeExact(hive, subKey, valueName, RRF_RT_REG_SZ, MemorySegment.NULL, data, size)
                    != ERROR_SUCCESS) {
                return Optional.empty();
            }
            return Optional.of(data.getString(0, StandardCharsets.UTF_16LE));
        } catch (Throwable unreadable) {
            return Optional.empty();
        }
    }

    static Optional<Integer> readNumber(String key, String name) {
        if (!isWindows()) {
            return Optional.empty();
        }
        try (Arena arena = Arena.ofConfined()) {
            MethodHandle get = function(arena, "RegGetValueW", FunctionDescriptor.of(ValueLayout.JAVA_INT,
                    ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.JAVA_INT,
                    ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.ADDRESS));
            MemorySegment size = arena.allocate(ValueLayout.JAVA_INT);
            size.set(ValueLayout.JAVA_INT, 0, Integer.BYTES);
            MemorySegment data = arena.allocate(ValueLayout.JAVA_INT);
            if ((int) get.invokeExact(currentUser(), wide(arena, key), wide(arena, name), RRF_RT_REG_DWORD,
                    MemorySegment.NULL, data, size) != ERROR_SUCCESS) {
                return Optional.empty();
            }
            return Optional.of(data.get(ValueLayout.JAVA_INT, 0));
        } catch (Throwable unreadable) {
            return Optional.empty();
        }
    }

    static boolean exists(String key) {
        if (!isWindows()) {
            return false;
        }
        try (Arena arena = Arena.ofConfined()) {
            MethodHandle open = function(arena, "RegOpenKeyExW", FunctionDescriptor.of(ValueLayout.JAVA_INT,
                    ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.JAVA_INT, ValueLayout.JAVA_INT,
                    ValueLayout.ADDRESS));
            MemorySegment opened = arena.allocate(ValueLayout.ADDRESS);
            if ((int) open.invokeExact(currentUser(), wide(arena, key), 0, KEY_READ, opened) != ERROR_SUCCESS) {
                return false;
            }
            close(arena, opened.get(ValueLayout.ADDRESS, 0));
            return true;
        } catch (Throwable unreadable) {
            return false;
        }
    }

    static boolean deleteTree(String key) {
        if (!isWindows()) {
            return false;
        }
        try (Arena arena = Arena.ofConfined()) {
            MethodHandle delete = function(arena, "RegDeleteTreeW",
                    FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS, ValueLayout.ADDRESS));
            int deleted = (int) delete.invokeExact(currentUser(), wide(arena, key));
            return deleted == ERROR_SUCCESS || deleted == ERROR_FILE_NOT_FOUND;
        } catch (Throwable refused) {
            return false;
        }
    }

    private static void close(Arena arena, MemorySegment key) throws Throwable {
        MethodHandle close = function(arena, "RegCloseKey", FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS));
        int ignoredClosed = (int) close.invokeExact(key);
    }

    private static MemorySegment currentUser() {
        return MemorySegment.ofAddress(HKEY_CURRENT_USER);
    }

    private static MemorySegment wide(Arena arena, String text) {
        return arena.allocateFrom(text, StandardCharsets.UTF_16LE);
    }

    private static MethodHandle function(Arena arena, String name, FunctionDescriptor shape) {
        SymbolLookup found = SymbolLookup.libraryLookup("advapi32", arena);
        return Linker.nativeLinker().downcallHandle(found.find(name).orElseThrow(), shape);
    }
}
