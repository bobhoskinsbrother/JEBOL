package org.jebol.adapter.host;

import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicLong;

public final class NetworkCameraPairing {

    public record Outcome(int status, List<Integer> asked) {

        public boolean isPaired() {
            return status == PAIRED || status == ALREADY_PAIRED;
        }
    }

    private static final String DEVICE_INFORMATION = "Windows.Devices.Enumeration.DeviceInformation";
    private static final UUID STATICS_2 = UUID.fromString("493b4f34-a84f-45fd-9167-15d1cb1bd1f9");
    private static final UUID DEVICE_INFORMATION_DEFAULT = UUID.fromString("aba0fb95-4398-489d-8e44-e6130927011f");
    private static final UUID DEVICE_INFORMATION_2 = UUID.fromString("f156a638-7997-48d9-a10c-269d46533f48");
    private static final UUID PAIRING = UUID.fromString("2c4769f5-f684-40d5-8469-e8dbaab70485");
    private static final UUID PAIRING_2 = UUID.fromString("f68612fd-0aee-4328-85cc-1c742bb1790d");
    private static final UUID CUSTOM_PAIRING = UUID.fromString("85138c02-4ee6-4914-8370-107a39144c0e");
    private static final UUID REQUESTED = UUID.fromString("f717fc56-de6b-487f-8376-0180aca69963");
    private static final UUID PAIRING_RESULT = UUID.fromString("072b02bf-dd95-4025-9b37-de51adba37b7");
    private static final UUID ASYNC_OPERATION = UUID.fromString("9fc2b0bb-e446-44e2-aa61-9cab8f636af2");
    private static final UUID COMPLETED_HANDLER = UUID.fromString("fcdcf02c-e5d8-4478-915a-4d90b74b83a5");
    private static final UUID TYPED_EVENT_HANDLER = UUID.fromString("9de1c534-6ae1-11e0-84e1-18a905bcc53f");

    private static final String DEVICE_INFORMATION_SIGNATURE =
            WinRt.classSignature(DEVICE_INFORMATION, DEVICE_INFORMATION_DEFAULT);
    private static final String PAIRING_RESULT_SIGNATURE =
            WinRt.classSignature("Windows.Devices.Enumeration.DevicePairingResult", PAIRING_RESULT);
    private static final UUID FIND_OPERATION =
            WinRt.parameterizedIid(WinRt.interfaceSignature(ASYNC_OPERATION, DEVICE_INFORMATION_SIGNATURE));
    private static final UUID FIND_COMPLETED =
            WinRt.parameterizedIid(WinRt.interfaceSignature(COMPLETED_HANDLER, DEVICE_INFORMATION_SIGNATURE));
    private static final UUID PAIR_OPERATION =
            WinRt.parameterizedIid(WinRt.interfaceSignature(ASYNC_OPERATION, PAIRING_RESULT_SIGNATURE));
    private static final UUID PAIR_COMPLETED =
            WinRt.parameterizedIid(WinRt.interfaceSignature(COMPLETED_HANDLER, PAIRING_RESULT_SIGNATURE));
    private static final UUID UNPAIRING_RESULT = UUID.fromString("66f44ad3-79d9-444b-92cf-a92ef72571c7");
    private static final String UNPAIRING_RESULT_SIGNATURE =
            WinRt.classSignature("Windows.Devices.Enumeration.DeviceUnpairingResult", UNPAIRING_RESULT);
    private static final UUID UNPAIR_OPERATION =
            WinRt.parameterizedIid(WinRt.interfaceSignature(ASYNC_OPERATION, UNPAIRING_RESULT_SIGNATURE));
    private static final UUID UNPAIR_COMPLETED =
            WinRt.parameterizedIid(WinRt.interfaceSignature(COMPLETED_HANDLER, UNPAIRING_RESULT_SIGNATURE));
    private static final UUID REQUESTED_HANDLER = WinRt.parameterizedIid(WinRt.interfaceSignature(
            TYPED_EVENT_HANDLER,
            WinRt.classSignature("Windows.Devices.Enumeration.DeviceInformationCustomPairing", CUSTOM_PAIRING),
            WinRt.classSignature("Windows.Devices.Enumeration.DevicePairingRequestedEventArgs", REQUESTED)));

    private static final int CREATE_FROM_ID_WITH_KIND = 7;
    private static final int GET_PAIRING = 7;
    private static final int IS_PAIRED = 6;
    private static final int GET_CUSTOM = 7;
    private static final int CUSTOM_PAIR_WITH_KINDS = 6;
    private static final int ADD_PAIRING_REQUESTED = 9;
    private static final int GET_PAIRING_KIND = 7;
    private static final int ACCEPT = 9;
    private static final int UNPAIR = 9;
    private static final int GET_STATUS = 6;
    private static final int SET_COMPLETED = 6;
    private static final int GET_RESULTS = 8;
    private static final int ASSOCIATION_ENDPOINT = 5;
    private static final int CONFIRM_ONLY = 1;
    private static final int PAIRED = 0;
    private static final int ALREADY_PAIRED = 3;
    private static final Duration PATIENCE = Duration.ofMinutes(2);

    private static final WinRt WIN_RT = new WinRt();
    private static final AtomicLong NEXT_ID = new AtomicLong();
    private static final Map<Long, CompletableFuture<Integer>> COMPLETIONS = new ConcurrentHashMap<>();
    private static final List<Integer> ASKED = new CopyOnWriteArrayList<>();
    private static final MemorySegment FIND_METHODS = delegateMethods(FIND_COMPLETED, "completed",
            MethodType.methodType(int.class, MemorySegment.class, MemorySegment.class, int.class),
            FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.JAVA_INT));
    private static final MemorySegment PAIR_METHODS = delegateMethods(PAIR_COMPLETED, "completed",
            MethodType.methodType(int.class, MemorySegment.class, MemorySegment.class, int.class),
            FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.JAVA_INT));
    private static final MemorySegment UNPAIR_METHODS = delegateMethods(UNPAIR_COMPLETED, "completed",
            MethodType.methodType(int.class, MemorySegment.class, MemorySegment.class, int.class),
            FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.JAVA_INT));
    private static final MemorySegment REQUESTED_METHODS = delegateMethods(REQUESTED_HANDLER, "requested",
            MethodType.methodType(int.class, MemorySegment.class, MemorySegment.class, MemorySegment.class),
            FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.ADDRESS));

    private NetworkCameraPairing() {
    }

    public static Outcome pair(String endpoint) {
        WIN_RT.enterApartment();
        ASKED.clear();
        MemorySegment device = find("NetworkCamera#" + endpoint);
        try {
            MemorySegment pairing = objectAt(WIN_RT.query(device, DEVICE_INFORMATION_2), GET_PAIRING);
            if (readFlag(pairing, IS_PAIRED)) {
                return new Outcome(ALREADY_PAIRED, List.of());
            }
            MemorySegment custom = objectAt(WIN_RT.query(pairing, PAIRING_2), GET_CUSTOM);
            try (Arena arena = Arena.ofConfined()) {
                MemorySegment token = arena.allocate(ValueLayout.JAVA_LONG);
                MemorySegment requested = SingleThreadCallback.windows()
                        .handOver(REQUESTED_METHODS, REQUESTED_HANDLER, NEXT_ID.incrementAndGet());
                try {
                    WinRt.check(WIN_RT.invoke(custom, ADD_PAIRING_REQUESTED, List.of(ValueLayout.ADDRESS,
                            ValueLayout.ADDRESS), requested, token), "hearing the pairing's questions");
                } finally {
                    WIN_RT.release(requested);
                }
                MemorySegment started = arena.allocate(ValueLayout.ADDRESS);
                WinRt.check(WIN_RT.invoke(custom, CUSTOM_PAIR_WITH_KINDS, List.of(ValueLayout.JAVA_INT,
                        ValueLayout.ADDRESS), CONFIRM_ONLY, started), "pairing");
                MemorySegment result = finish(started.get(ValueLayout.ADDRESS, 0), PAIR_OPERATION,
                        PAIR_METHODS, PAIR_COMPLETED);
                MemorySegment status = arena.allocate(ValueLayout.JAVA_INT);
                WinRt.check(WIN_RT.invoke(WIN_RT.query(result, PAIRING_RESULT), GET_STATUS,
                        List.of(ValueLayout.ADDRESS), status), "reading the pairing's result");
                return new Outcome(status.get(ValueLayout.JAVA_INT, 0), List.copyOf(ASKED));
            }
        } finally {
            WIN_RT.release(device);
        }
    }

    public static int unpair(String endpoint) {
        WIN_RT.enterApartment();
        MemorySegment device = find("NetworkCamera#" + endpoint);
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment pairing = objectAt(WIN_RT.query(device, DEVICE_INFORMATION_2), GET_PAIRING);
            MemorySegment started = arena.allocate(ValueLayout.ADDRESS);
            WinRt.check(WIN_RT.invoke(WIN_RT.query(pairing, PAIRING_2), UNPAIR, List.of(ValueLayout.ADDRESS),
                    started), "unpairing");
            MemorySegment result = finish(started.get(ValueLayout.ADDRESS, 0), UNPAIR_OPERATION,
                    UNPAIR_METHODS, UNPAIR_COMPLETED);
            MemorySegment status = arena.allocate(ValueLayout.JAVA_INT);
            WinRt.check(WIN_RT.invoke(WIN_RT.query(result, UNPAIRING_RESULT), GET_STATUS,
                    List.of(ValueLayout.ADDRESS), status), "reading the unpairing's result");
            return status.get(ValueLayout.JAVA_INT, 0);
        } finally {
            WIN_RT.release(device);
        }
    }

    private static MemorySegment find(String id) {
        MemorySegment statics = WIN_RT.factory(DEVICE_INFORMATION, STATICS_2);
        MemorySegment name = WIN_RT.string(id);
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment started = arena.allocate(ValueLayout.ADDRESS);
            WinRt.check(WIN_RT.invoke(statics, CREATE_FROM_ID_WITH_KIND, List.of(ValueLayout.ADDRESS,
                    ValueLayout.ADDRESS, ValueLayout.JAVA_INT, ValueLayout.ADDRESS), name, MemorySegment.NULL,
                    ASSOCIATION_ENDPOINT, started), "finding " + id);
            return finish(started.get(ValueLayout.ADDRESS, 0), FIND_OPERATION, FIND_METHODS, FIND_COMPLETED);
        } finally {
            WIN_RT.deleteString(name);
            WIN_RT.release(statics);
        }
    }

    private static MemorySegment finish(MemorySegment started, UUID operationType, MemorySegment methods,
                                        UUID handler) {
        MemorySegment operation = WIN_RT.query(started, operationType);
        long id = NEXT_ID.incrementAndGet();
        CompletableFuture<Integer> finished = new CompletableFuture<>();
        COMPLETIONS.put(id, finished);
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment completed = SingleThreadCallback.windows().handOver(methods, handler, id);
            try {
                WinRt.check(WIN_RT.invoke(operation, SET_COMPLETED, List.of(ValueLayout.ADDRESS), completed),
                        "waiting on Windows");
            } finally {
                WIN_RT.release(completed);
            }
            finished.get(PATIENCE.toMillis(), TimeUnit.MILLISECONDS);
            MemorySegment result = arena.allocate(ValueLayout.ADDRESS);
            WinRt.check(WIN_RT.invoke(operation, GET_RESULTS, List.of(ValueLayout.ADDRESS), result),
                    "reading Windows' answer");
            return result.get(ValueLayout.ADDRESS, 0);
        } catch (ExecutionException | TimeoutException failed) {
            throw new IllegalStateException("Windows gave no answer", failed);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(interrupted);
        } finally {
            COMPLETIONS.remove(id);
            WIN_RT.release(operation);
            WIN_RT.release(started);
        }
    }

    private static MemorySegment objectAt(MemorySegment object, int slot) {
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment answer = arena.allocate(ValueLayout.ADDRESS);
            WinRt.check(WIN_RT.invoke(object, slot, List.of(ValueLayout.ADDRESS), answer), "reading slot " + slot);
            return answer.get(ValueLayout.ADDRESS, 0);
        }
    }

    private static boolean readFlag(MemorySegment object, int slot) {
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment answer = arena.allocate(ValueLayout.JAVA_BYTE);
            WinRt.check(WIN_RT.invoke(object, slot, List.of(ValueLayout.ADDRESS), answer), "reading slot " + slot);
            return answer.get(ValueLayout.JAVA_BYTE, 0) != 0;
        }
    }

    private static MemorySegment delegateMethods(UUID handler, String name, MethodType type,
                                                 FunctionDescriptor shape) {
        try {
            List<MemorySegment> methods = new ArrayList<>(WinRt.unknownMethods(Set.of(handler)));
            methods.add(WinRt.upcall(MethodHandles.lookup().findStatic(NetworkCameraPairing.class, name, type),
                    shape));
            return WinRt.vtable(methods);
        } catch (ReflectiveOperationException missing) {
            throw new IllegalStateException(missing);
        }
    }

    private static int completed(MemorySegment self, MemorySegment operation, int status) {
        CompletableFuture<Integer> waiting = COMPLETIONS.get(SingleThreadCallback.readId(self));
        if (waiting != null) {
            waiting.complete(status);
        }
        return WinRt.OK;
    }

    private static int requested(MemorySegment self, MemorySegment custom, MemorySegment request) {
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment kind = arena.allocate(ValueLayout.JAVA_INT);
            WIN_RT.invoke(request, GET_PAIRING_KIND, List.of(ValueLayout.ADDRESS), kind);
            ASKED.add(kind.get(ValueLayout.JAVA_INT, 0));
            return WIN_RT.invoke(request, ACCEPT, List.of());
        }
    }
}
