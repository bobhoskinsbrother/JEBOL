package org.jebol.adapter.host;

import org.jebol.testing.RunsOn;
import org.jebol.testing.TestTarget;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

@RunsOn(value = TestTarget.DESKTOP_WINDOWS, because = "it hands COM objects to Windows' own marshalling")
class SingleThreadCallbackTest {

    private static final UUID ACTION_COMPLETED = UUID.fromString("a4ed5c81-76c9-40bd-8be6-b1d90fb20ae7");
    private static final int INVOKE = 3;
    private static final int STARTED = 1;
    private static final LinkedBlockingQueue<String> HEARD = new LinkedBlockingQueue<>();
    private static final MemorySegment ACTION_COMPLETED_METHODS = methods();

    private final SingleThreadCallback callbacks = SingleThreadCallback.windows();
    private final WinRt winRt = new WinRt();

    private static MemorySegment methods() {
        try {
            List<MemorySegment> methods = new ArrayList<>(WinRt.unknownMethods(Set.of(ACTION_COMPLETED)));
            methods.add(WinRt.upcall(MethodHandles.lookup().findStatic(SingleThreadCallbackTest.class, "invoked",
                            MethodType.methodType(int.class, MemorySegment.class, MemorySegment.class, int.class)),
                    FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS, ValueLayout.ADDRESS,
                            ValueLayout.JAVA_INT)));
            return WinRt.vtable(methods);
        } catch (ReflectiveOperationException missing) {
            throw new IllegalStateException(missing);
        }
    }

    private static int invoked(MemorySegment self, MemorySegment action, int status) {
        String thread = SingleThreadCallback.windows().isCurrent() ? "the callback thread" : Thread.currentThread().getName();
        HEARD.add("id " + SingleThreadCallback.readId(self) + " status " + status + " on " + thread);
        return WinRt.OK;
    }

    private String heard() throws InterruptedException {
        return HEARD.poll(30, TimeUnit.SECONDS);
    }

    @Test
    @DisplayName("an object handed over is called on the callback thread, though the call is made on another, with the id it was given")
    void callsArriveOnTheCallbackThread() throws InterruptedException {
        winRt.enterApartment();
        MemorySegment proxy = callbacks.handOver(ACTION_COMPLETED_METHODS, ACTION_COMPLETED, 42);
        try {
            assertThat(callbacks.isCurrent()).isFalse();

            WinRt.check(winRt.invoke(proxy, INVOKE, List.of(ValueLayout.ADDRESS, ValueLayout.JAVA_INT),
                    MemorySegment.NULL, STARTED), "calling the proxy");

            assertThat(heard()).isEqualTo("id 42 status 1 on the callback thread");
        } finally {
            winRt.release(proxy);
        }
    }

    @Test
    @DisplayName("a proxy asked for on one thread may be called from any other in the multithreaded apartment")
    void aProxyIsCalledFromAnotherThread() throws Exception {
        winRt.enterApartment();
        MemorySegment proxy = callbacks.handOver(ACTION_COMPLETED_METHODS, ACTION_COMPLETED, 7);
        try {
            Thread caller = Thread.ofPlatform().start(() -> {
                WinRt elsewhere = new WinRt();
                elsewhere.enterApartment();
                WinRt.check(elsewhere.invoke(proxy, INVOKE, List.of(ValueLayout.ADDRESS, ValueLayout.JAVA_INT),
                        MemorySegment.NULL, STARTED), "calling the proxy from another thread");
            });
            caller.join();

            assertThat(heard()).isEqualTo("id 7 status 1 on the callback thread");
        } finally {
            winRt.release(proxy);
        }
    }

    @Test
    @DisplayName("work given to it runs on the callback thread and its answer comes back")
    void workRunsOnTheCallbackThread() {
        assertThat(callbacks.call(callbacks::isCurrent)).isTrue();
    }
}
