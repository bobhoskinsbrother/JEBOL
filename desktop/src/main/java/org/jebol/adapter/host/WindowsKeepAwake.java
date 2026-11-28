package org.jebol.adapter.host;

import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.SymbolLookup;
import java.lang.foreign.ValueLayout;
import java.lang.invoke.MethodHandle;
import java.util.concurrent.CountDownLatch;

@SuppressWarnings("restricted")
public final class WindowsKeepAwake implements KeepAwake {

    private static final int ES_CONTINUOUS = 0x80000000;
    private static final int ES_SYSTEM_REQUIRED = 0x00000001;
    private static final int PROCESS_POWER_THROTTLING = 4;
    private static final int POWER_THROTTLING_VERSION = 1;
    private static final int EXECUTION_SPEED = 1;
    private static final int THROTTLING_STATE_BYTES = 12;
    private static final long VERSION_AT = 0;
    private static final long CONTROL_MASK_AT = 4;
    private static final long STATE_MASK_AT = 8;

    private Thread holding;
    private CountDownLatch released;

    @Override
    public synchronized void hold() {
        if (holding != null) {
            return;
        }
        released = new CountDownLatch(1);
        CountDownLatch letGo = released;
        holding = Thread.ofPlatform().daemon().name("jebol-keep-awake").start(() -> {
            setExecutionState(ES_CONTINUOUS | ES_SYSTEM_REQUIRED);
            stopThrottling();
            try {
                letGo.await();
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            } finally {
                setExecutionState(ES_CONTINUOUS);
            }
        });
    }

    @Override
    public synchronized void release() {
        if (holding == null) {
            return;
        }
        released.countDown();
        holding = null;
    }

    private static void setExecutionState(int flags) {
        try (Arena arena = Arena.ofConfined()) {
            MethodHandle set = kernel32(arena, "SetThreadExecutionState",
                    FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.JAVA_INT));
            int ignoredPrevious = (int) set.invokeExact(flags);
        } catch (Throwable unavailable) {
            throw new IllegalStateException("SetThreadExecutionState could not be called", unavailable);
        }
    }

    private static void stopThrottling() {
        try (Arena arena = Arena.ofConfined()) {
            MethodHandle current = kernel32(arena, "GetCurrentProcess", FunctionDescriptor.of(ValueLayout.ADDRESS));
            MethodHandle set = kernel32(arena, "SetProcessInformation", FunctionDescriptor.of(ValueLayout.JAVA_INT,
                    ValueLayout.ADDRESS, ValueLayout.JAVA_INT, ValueLayout.ADDRESS, ValueLayout.JAVA_INT));
            MemorySegment state = arena.allocate(THROTTLING_STATE_BYTES);
            state.set(ValueLayout.JAVA_INT, VERSION_AT, POWER_THROTTLING_VERSION);
            state.set(ValueLayout.JAVA_INT, CONTROL_MASK_AT, EXECUTION_SPEED);
            state.set(ValueLayout.JAVA_INT, STATE_MASK_AT, 0);
            MemorySegment process = (MemorySegment) current.invokeExact();
            int ignoredDone = (int) set.invokeExact(process, PROCESS_POWER_THROTTLING, state, THROTTLING_STATE_BYTES);
        } catch (Throwable unavailable) {
            throw new IllegalStateException("SetProcessInformation could not be called", unavailable);
        }
    }

    private static MethodHandle kernel32(Arena arena, String name, FunctionDescriptor descriptor) {
        MemorySegment function = SymbolLookup.libraryLookup("kernel32", arena).find(name).orElseThrow();
        return Linker.nativeLinker().downcallHandle(function, descriptor);
    }
}
