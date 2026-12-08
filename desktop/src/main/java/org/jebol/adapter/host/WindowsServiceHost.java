package org.jebol.adapter.host;

import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.SymbolLookup;
import java.lang.foreign.ValueLayout;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.locks.LockSupport;

@SuppressWarnings("restricted")
public final class WindowsServiceHost {

    static final int SERVICE_WIN32_OWN_PROCESS = 0x10;
    static final int SERVICE_STOPPED = 1;
    static final int SERVICE_STOP_PENDING = 3;
    static final int SERVICE_RUNNING = 4;
    static final int SERVICE_ACCEPT_STOP = 0x1;
    static final int SERVICE_ACCEPT_SHUTDOWN = 0x4;
    static final int SERVICE_CONTROL_STOP = 1;
    static final int SERVICE_CONTROL_SHUTDOWN = 5;
    private static final int NO_ERROR = 0;
    private static final int STATUS_FIELDS = 7;
    private static final long STATUS_BYTES = STATUS_FIELDS * Integer.BYTES;
    private static final long TYPE_AT = 0;
    private static final long STATE_AT = 4;
    private static final long ACCEPTED_AT = 8;
    private static final long TABLE_ENTRY_BYTES = 2L * ValueLayout.ADDRESS.byteSize();

    private static Arena forever;
    private static String serviceName;
    private static Runnable serviceWork;
    private static volatile MemorySegment statusHandle = MemorySegment.NULL;

    private WindowsServiceHost() {
    }

    public static synchronized void run(String name, Runnable work) {
        serviceName = name;
        serviceWork = work;
        forever = Arena.ofShared();
        try {
            MethodHandle main = MethodHandles.lookup().findStatic(WindowsServiceHost.class, "serviceMain",
                    MethodType.methodType(void.class, int.class, MemorySegment.class));
            MemorySegment mainStub = Linker.nativeLinker().upcallStub(main,
                    FunctionDescriptor.ofVoid(ValueLayout.JAVA_INT, ValueLayout.ADDRESS), forever);
            MemorySegment table = forever.allocate(2 * TABLE_ENTRY_BYTES);
            table.set(ValueLayout.ADDRESS, 0, wide(forever, name));
            table.set(ValueLayout.ADDRESS, ValueLayout.ADDRESS.byteSize(), mainStub);
            MethodHandle dispatch = advapi32("StartServiceCtrlDispatcherW",
                    FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS));
            int dispatched = (int) dispatch.invokeExact(table);
            if (dispatched == 0) {
                throw new IllegalStateException("Windows did not start " + name + " as a service");
            }
        } catch (RuntimeException | Error thrown) {
            throw thrown;
        } catch (Throwable unavailable) {
            throw new IllegalStateException("the service control manager could not be reached", unavailable);
        }
    }

    private static void serviceMain(int argumentCount, MemorySegment arguments) {
        try {
            MethodHandle handler = MethodHandles.lookup().findStatic(WindowsServiceHost.class, "control",
                    MethodType.methodType(int.class, int.class, int.class, MemorySegment.class, MemorySegment.class));
            MemorySegment handlerStub = Linker.nativeLinker().upcallStub(handler,
                    FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.JAVA_INT, ValueLayout.JAVA_INT,
                            ValueLayout.ADDRESS, ValueLayout.ADDRESS), forever);
            MethodHandle register = advapi32("RegisterServiceCtrlHandlerExW",
                    FunctionDescriptor.of(ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.ADDRESS,
                            ValueLayout.ADDRESS));
            statusHandle = (MemorySegment) register.invokeExact(wide(forever, serviceName), handlerStub,
                    MemorySegment.NULL);
            report(SERVICE_RUNNING, SERVICE_ACCEPT_STOP | SERVICE_ACCEPT_SHUTDOWN);
            serviceWork.run();
            report(SERVICE_STOPPED, 0);
        } catch (Throwable failed) {
            report(SERVICE_STOPPED, 0);
        }
        holdThreadUntilProcessExits();
    }

    private static void holdThreadUntilProcessExits() {
        while (true) {
            LockSupport.park();
        }
    }

    private static int control(int control, int eventType, MemorySegment eventData, MemorySegment context) {
        if (control == SERVICE_CONTROL_STOP || control == SERVICE_CONTROL_SHUTDOWN) {
            report(SERVICE_STOP_PENDING, 0);
            Thread.ofPlatform().start(() -> {
                report(SERVICE_STOPPED, 0);
                Runtime.getRuntime().exit(0);
            });
        }
        return NO_ERROR;
    }

    private static void report(int state, int accepted) {
        if (statusHandle.equals(MemorySegment.NULL)) {
            return;
        }
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment status = arena.allocate(STATUS_BYTES);
            status.set(ValueLayout.JAVA_INT, TYPE_AT, SERVICE_WIN32_OWN_PROCESS);
            status.set(ValueLayout.JAVA_INT, STATE_AT, state);
            status.set(ValueLayout.JAVA_INT, ACCEPTED_AT, accepted);
            MethodHandle set = advapi32("SetServiceStatus",
                    FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS, ValueLayout.ADDRESS));
            int ignoredSet = (int) set.invokeExact(statusHandle, status);
        } catch (Throwable unreported) {
            throw new IllegalStateException("Windows was not told the service's state", unreported);
        }
    }

    private static MethodHandle advapi32(String function, FunctionDescriptor descriptor) {
        MemorySegment found = SymbolLookup.libraryLookup("advapi32", forever).find(function).orElseThrow();
        return Linker.nativeLinker().downcallHandle(found, descriptor);
    }

    private static MemorySegment wide(Arena arena, String text) {
        byte[] encoded = (text + "\0").getBytes(StandardCharsets.UTF_16LE);
        MemorySegment written = arena.allocate(encoded.length);
        written.copyFrom(MemorySegment.ofArray(encoded));
        return written;
    }
}
