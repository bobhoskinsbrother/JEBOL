package org.jebol.adapter.host;

import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemoryLayout;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.StructLayout;
import java.lang.foreign.SymbolLookup;
import java.lang.foreign.ValueLayout;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.VarHandle;

@SuppressWarnings("restricted")
public final class LinuxLibc {

    public static final int O_RDWR = 2;
    public static final int O_NONBLOCK = 0x800;
    public static final int O_CLOEXEC = 0x80000;
    public static final int PROT_READ = 1;
    public static final int MAP_SHARED = 1;
    public static final short POLLIN = 1;
    public static final int EINTR = 4;
    public static final int EAGAIN = 11;
    public static final int EACCES = 13;
    public static final int EPERM = 1;
    public static final int EBUSY = 16;
    public static final int ENOENT = 2;
    public static final int ENODEV = 19;
    public static final int ENXIO = 6;
    public static final int EINVAL = 22;

    public static final class Failed extends RuntimeException {

        private static final long serialVersionUID = 1L;

        private final int errno;

        Failed(String call, int errno) {
            super(call + " failed with errno " + errno, null, false, false);
            this.errno = errno;
        }

        public int errno() {
            return errno;
        }
    }

    private static final Linker LINKER = Linker.nativeLinker();
    private static final SymbolLookup LIBC = LINKER.defaultLookup();
    private static final StructLayout CALL_STATE = Linker.Option.captureStateLayout();
    private static final VarHandle ERRNO = CALL_STATE.varHandle(MemoryLayout.PathElement.groupElement("errno"));
    private static final Linker.Option CAPTURE_ERRNO = Linker.Option.captureCallState("errno");

    private static final MethodHandle OPEN = downcall("open",
            FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS, ValueLayout.JAVA_INT),
            CAPTURE_ERRNO, Linker.Option.firstVariadicArg(2));
    private static final MethodHandle CLOSE = downcall("close",
            FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.JAVA_INT), CAPTURE_ERRNO);
    private static final MethodHandle IOCTL = downcall("ioctl",
            FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.JAVA_INT, ValueLayout.JAVA_LONG,
                    ValueLayout.ADDRESS),
            CAPTURE_ERRNO, Linker.Option.firstVariadicArg(2));
    private static final MethodHandle MMAP = downcall("mmap",
            FunctionDescriptor.of(ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.JAVA_LONG,
                    ValueLayout.JAVA_INT, ValueLayout.JAVA_INT, ValueLayout.JAVA_INT, ValueLayout.JAVA_LONG),
            CAPTURE_ERRNO);
    private static final MethodHandle MUNMAP = downcall("munmap",
            FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS, ValueLayout.JAVA_LONG), CAPTURE_ERRNO);
    private static final MethodHandle POLL = downcall("poll",
            FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS, ValueLayout.JAVA_LONG,
                    ValueLayout.JAVA_INT),
            CAPTURE_ERRNO);
    private static final MethodHandle WRITE = downcall("write",
            FunctionDescriptor.of(ValueLayout.JAVA_LONG, ValueLayout.JAVA_INT, ValueLayout.ADDRESS,
                    ValueLayout.JAVA_LONG),
            CAPTURE_ERRNO);

    private static final long MAP_FAILED = -1L;
    private static final int POLLFD_BYTES = 8;
    private static final long POLLFD_EVENTS_AT = 4;
    private static final long POLLFD_REVENTS_AT = 6;

    private LinuxLibc() {
    }

    private static MethodHandle downcall(String name, FunctionDescriptor descriptor, Linker.Option... options) {
        return LINKER.downcallHandle(LIBC.find(name).orElseThrow(), descriptor, options);
    }

    public static int open(String path, int flags) {
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment state = arena.allocate(CALL_STATE);
            int descriptor = (int) OPEN.invokeExact(state, arena.allocateFrom(path), flags);
            return requireSuccess("open " + path, descriptor, state);
        } catch (Failed failed) {
            throw failed;
        } catch (Throwable unreachable) {
            throw new IllegalStateException("open could not be called", unreachable);
        }
    }

    public static void close(int descriptor) {
        try (Arena arena = Arena.ofConfined()) {
            int ignoredResult = (int) CLOSE.invokeExact(arena.allocate(CALL_STATE), descriptor);
        } catch (Throwable unreachable) {
            throw new IllegalStateException("close could not be called", unreachable);
        }
    }

    public static void ioctl(int descriptor, long request, MemorySegment argument) {
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment state = arena.allocate(CALL_STATE);
            int result;
            do {
                result = (int) IOCTL.invokeExact(state, descriptor, request, argument);
            } while (result < 0 && readErrno(state) == EINTR);
            requireSuccess("ioctl " + Long.toHexString(request), result, state);
        } catch (Failed failed) {
            throw failed;
        } catch (Throwable unreachable) {
            throw new IllegalStateException("ioctl could not be called", unreachable);
        }
    }

    public static MemorySegment mapShared(int descriptor, long length, long offset) {
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment state = arena.allocate(CALL_STATE);
            MemorySegment mapped = (MemorySegment) MMAP.invokeExact(state, MemorySegment.NULL, length, PROT_READ,
                    MAP_SHARED, descriptor, offset);
            if (mapped.address() == MAP_FAILED) {
                throw new Failed("mmap", readErrno(state));
            }
            return mapped.reinterpret(length);
        } catch (Failed failed) {
            throw failed;
        } catch (Throwable unreachable) {
            throw new IllegalStateException("mmap could not be called", unreachable);
        }
    }

    public static void unmap(MemorySegment mapped) {
        try (Arena arena = Arena.ofConfined()) {
            int ignoredResult = (int) MUNMAP.invokeExact(arena.allocate(CALL_STATE), mapped, mapped.byteSize());
        } catch (Throwable unreachable) {
            throw new IllegalStateException("munmap could not be called", unreachable);
        }
    }

    public static boolean awaitReadable(int descriptor, int milliseconds) {
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment state = arena.allocate(CALL_STATE);
            MemorySegment polled = arena.allocate(POLLFD_BYTES);
            polled.set(ValueLayout.JAVA_INT, 0, descriptor);
            polled.set(ValueLayout.JAVA_SHORT, POLLFD_EVENTS_AT, POLLIN);
            int ready = (int) POLL.invokeExact(state, polled, 1L, milliseconds);
            if (ready < 0 && readErrno(state) == EINTR) {
                return false;
            }
            requireSuccess("poll", ready, state);
            return ready > 0 && (polled.get(ValueLayout.JAVA_SHORT, POLLFD_REVENTS_AT) & POLLIN) != 0;
        } catch (Failed failed) {
            throw failed;
        } catch (Throwable unreachable) {
            throw new IllegalStateException("poll could not be called", unreachable);
        }
    }

    public static void writeAll(int descriptor, byte[] bytes) {
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment state = arena.allocate(CALL_STATE);
            MemorySegment from = arena.allocateFrom(ValueLayout.JAVA_BYTE, bytes);
            long written = 0;
            while (written < bytes.length) {
                long wrote = (long) WRITE.invokeExact(state, descriptor, from.asSlice(written),
                        bytes.length - written);
                if (wrote < 0) {
                    throw new Failed("write", readErrno(state));
                }
                written += wrote;
            }
        } catch (Failed failed) {
            throw failed;
        } catch (Throwable unreachable) {
            throw new IllegalStateException("write could not be called", unreachable);
        }
    }

    private static int requireSuccess(String call, int result, MemorySegment state) {
        if (result < 0) {
            throw new Failed(call, readErrno(state));
        }
        return result;
    }

    private static int readErrno(MemorySegment state) {
        return (int) ERRNO.get(state, 0L);
    }
}
