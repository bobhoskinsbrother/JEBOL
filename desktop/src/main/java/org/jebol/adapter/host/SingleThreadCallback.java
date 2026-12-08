package org.jebol.adapter.host;

import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.SymbolLookup;
import java.lang.foreign.ValueLayout;
import java.lang.invoke.MethodHandle;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ConcurrentLinkedQueue;

@SuppressWarnings("restricted")
final class SingleThreadCallback {

    private static final Linker LINKER = Linker.nativeLinker();
    private static final Arena FOREVER = Arena.global();
    private static final int SINGLE_THREADED = 0;
    private static final int MULTITHREADED = 1;
    private static final int WAKE = 0x8000;
    private static final int PEEK_WITHOUT_REMOVING = 0;
    private static final long MESSAGE_BYTES = 48;
    private static final long WINDOW_AT = 0;
    private static final long KIND_AT = 8;
    private static final long ID_AT = ValueLayout.ADDRESS.byteSize();
    private static final long OBJECT_BYTES = ID_AT + Long.BYTES;

    private final SymbolLookup combase = SymbolLookup.libraryLookup("combase", FOREVER);
    private final SymbolLookup ole32 = SymbolLookup.libraryLookup("ole32", FOREVER);
    private final SymbolLookup user32 = SymbolLookup.libraryLookup("user32", FOREVER);
    private final SymbolLookup kernel32 = SymbolLookup.libraryLookup("kernel32", FOREVER);
    private final MethodHandle enterApartment = function(combase, "RoInitialize",
            FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.JAVA_INT));
    private final MethodHandle keepMultithreadedApartment = function(combase, "CoIncrementMTAUsage",
            FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS));
    private final MethodHandle marshal = function(ole32, "CoMarshalInterThreadInterfaceInStream",
            FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.ADDRESS));
    private final MethodHandle unmarshal = function(ole32, "CoGetInterfaceAndReleaseStream",
            FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.ADDRESS));
    private final MethodHandle peekMessage = function(user32, "PeekMessageW", FunctionDescriptor.of(
            ValueLayout.JAVA_INT, ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.JAVA_INT,
            ValueLayout.JAVA_INT, ValueLayout.JAVA_INT));
    private final MethodHandle getMessage = function(user32, "GetMessageW", FunctionDescriptor.of(
            ValueLayout.JAVA_INT, ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.JAVA_INT, ValueLayout.JAVA_INT));
    private final MethodHandle translateMessage = function(user32, "TranslateMessage",
            FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS));
    private final MethodHandle dispatchMessage = function(user32, "DispatchMessageW",
            FunctionDescriptor.of(ValueLayout.JAVA_LONG, ValueLayout.ADDRESS));
    private final MethodHandle postThreadMessage = function(user32, "PostThreadMessageW", FunctionDescriptor.of(
            ValueLayout.JAVA_INT, ValueLayout.JAVA_INT, ValueLayout.JAVA_INT, ValueLayout.JAVA_LONG,
            ValueLayout.JAVA_LONG));
    private final MethodHandle currentThreadId = function(kernel32, "GetCurrentThreadId",
            FunctionDescriptor.of(ValueLayout.JAVA_INT));
    private final ConcurrentLinkedQueue<Runnable> work = new ConcurrentLinkedQueue<>();
    private final CompletableFuture<Integer> windowsThreadId = new CompletableFuture<>();
    private final Thread thread = Thread.ofPlatform().daemon().name("jebol-windows-callbacks").unstarted(this::serve);

    private static final class Started {

        private static final SingleThreadCallback WINDOWS = start();

        private static SingleThreadCallback start() {
            SingleThreadCallback started = new SingleThreadCallback();
            started.thread.start();
            started.windowsThreadId.join();
            return started;
        }
    }

    private SingleThreadCallback() {
    }

    static SingleThreadCallback windows() {
        return Started.WINDOWS;
    }

    static long readId(MemorySegment self) {
        return self.reinterpret(OBJECT_BYTES).get(ValueLayout.JAVA_LONG, ID_AT);
    }

    boolean isCurrent() {
        return Thread.currentThread() == thread;
    }

    <T> T call(Callable<T> asked) {
        CompletableFuture<T> answered = new CompletableFuture<>();
        Runnable answering = () -> {
            try {
                answered.complete(asked.call());
            } catch (Throwable failed) {
                answered.completeExceptionally(failed);
            }
        };
        if (isCurrent()) {
            answering.run();
        } else {
            work.add(answering);
            wake();
        }
        try {
            return answered.join();
        } catch (CompletionException failed) {
            if (failed.getCause() instanceof RuntimeException thrown) {
                throw thrown;
            }
            throw new IllegalStateException(failed.getCause());
        }
    }

    MemorySegment handOver(MemorySegment methods, UUID wanted, long id) {
        MemorySegment object = makeCallbackObject(methods, id);
        MemorySegment stream = call(() -> marshalFromHere(object, wanted));
        int ignoredAlreadyEntered = (int) invoke(enterApartment, MULTITHREADED);
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment proxy = arena.allocate(ValueLayout.ADDRESS);
            WinRt.check((int) invoke(unmarshal, stream, WinRt.guid(arena, wanted), proxy), "taking a proxy for " + wanted);
            return proxy.get(ValueLayout.ADDRESS, 0);
        }
    }

    int registerClassObject(UUID classId, MemorySegment factoryMethods, MemorySegment instanceMethods) {
        return call(() -> {
            MemorySegment instance = makeCallbackObject(instanceMethods, 0);
            MemorySegment factory = makeCallbackObject(factoryMethods, instance.address());
            try (Arena arena = Arena.ofConfined()) {
                return new WinRt().registerClassObject(classId, factory, arena.allocate(ValueLayout.JAVA_INT));
            }
        });
    }

    private static MemorySegment makeCallbackObject(MemorySegment methods, long id) {
        MemorySegment object = FOREVER.allocate(OBJECT_BYTES, ValueLayout.ADDRESS.byteAlignment());
        object.set(ValueLayout.ADDRESS, 0, methods);
        object.set(ValueLayout.JAVA_LONG, ID_AT, id);
        return object;
    }

    private MemorySegment marshalFromHere(MemorySegment object, UUID wanted) {
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment stream = arena.allocate(ValueLayout.ADDRESS);
            WinRt.check((int) invoke(marshal, WinRt.guid(arena, wanted), object, stream), "handing over " + wanted);
            return stream.get(ValueLayout.ADDRESS, 0);
        }
    }

    private void serve() {
        int ignoredEntered = (int) invoke(enterApartment, SINGLE_THREADED);
        try (Arena arena = Arena.ofConfined()) {
            int ignoredKept = (int) invoke(keepMultithreadedApartment, arena.allocate(ValueLayout.ADDRESS));
            MemorySegment message = arena.allocate(MESSAGE_BYTES, ValueLayout.ADDRESS.byteAlignment());
            int ignoredQueueMade = (int) invoke(peekMessage, message, MemorySegment.NULL, 0, 0, PEEK_WITHOUT_REMOVING);
            windowsThreadId.complete((int) invoke(currentThreadId));
            while ((int) invoke(getMessage, message, MemorySegment.NULL, 0, 0) > 0) {
                if (isWake(message)) {
                    runQueuedWork();
                } else {
                    int ignoredTranslated = (int) invoke(translateMessage, message);
                    long ignoredDispatched = (long) invoke(dispatchMessage, message);
                }
            }
        }
    }

    private static boolean isWake(MemorySegment message) {
        return message.get(ValueLayout.ADDRESS, WINDOW_AT).equals(MemorySegment.NULL)
                && message.get(ValueLayout.JAVA_INT, KIND_AT) == WAKE;
    }

    private void runQueuedWork() {
        Runnable next = work.poll();
        while (next != null) {
            next.run();
            next = work.poll();
        }
    }

    private void wake() {
        int ignoredPosted = (int) invoke(postThreadMessage, windowsThreadId.join(), WAKE, 0L, 0L);
    }

    private static MethodHandle function(SymbolLookup library, String name, FunctionDescriptor shape) {
        return LINKER.downcallHandle(library.find(name).orElseThrow(), shape);
    }

    private static Object invoke(MethodHandle handle, Object... arguments) {
        try {
            return handle.invokeWithArguments(arguments);
        } catch (Throwable unexpected) {
            throw new IllegalStateException(unexpected);
        }
    }
}
