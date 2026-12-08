package org.jebol.adapter.host;

import org.jebol.domain.host.LocationMoves;
import org.jebol.domain.host.LocationPort;
import org.jebol.domain.host.LocationPrecision;
import org.jebol.domain.host.LocationRequest;
import org.jebol.domain.host.LocationWatch;
import org.jebol.domain.host.Position;

import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.MemoryLayout;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicLong;

public final class WindowsLocation implements LocationPort {

    static final String CONSENT = "SOFTWARE\\Microsoft\\Windows\\CurrentVersion\\CapabilityAccessManager\\ConsentStore\\location";
    static final String DESKTOP_APPS_CONSENT = CONSENT + "\\NonPackaged";
    private static final String DENY = "Deny";
    private static final String LOCATION_IS_OFF = "location is off";

    private static final String GEOLOCATOR = "Windows.Devices.Geolocation.Geolocator";
    private static final UUID GEOLOCATOR_INTERFACE = UUID.fromString("a9c3bf62-4524-4989-8aa9-de019d2e551f");
    private static final UUID GEOPOSITION = UUID.fromString("c18d0454-7d41-4ff7-a957-9dffb4ef7f5b");
    private static final UUID COORDINATE_WITH_POINT = UUID.fromString("feea0525-d22c-4d46-b527-0b96066fc7db");
    private static final UUID GEOPOINT = UUID.fromString("6bfa00eb-e56e-49bb-9caf-cbaa78a8bcef");
    private static final UUID GEOSHAPE = UUID.fromString("c99ca2af-c729-43c1-8fab-d6dec914df7e");
    private static final UUID POSITION_CHANGED = UUID.fromString("37859ce5-9d1e-46c5-bf3b-6ad8cac1a093");
    private static final UUID STATUS_CHANGED = UUID.fromString("3453d2da-8c93-4111-a205-9aecfc9be5c0");
    private static final UUID ASYNC_OPERATION = UUID.fromString("9fc2b0bb-e446-44e2-aa61-9cab8f636af2");
    private static final UUID COMPLETED_HANDLER = UUID.fromString("fcdcf02c-e5d8-4478-915a-4d90b74b83a5");
    private static final UUID TYPED_EVENT_HANDLER = UUID.fromString("9de1c534-6ae1-11e0-84e1-18a905bcc53f");

    private static final String GEOPOSITION_SIGNATURE =
            WinRt.classSignature("Windows.Devices.Geolocation.Geoposition", GEOPOSITION);
    private static final String GEOLOCATOR_SIGNATURE = WinRt.classSignature(GEOLOCATOR, GEOLOCATOR_INTERFACE);
    static final UUID GEOPOSITION_OPERATION =
            WinRt.parameterizedIid(WinRt.interfaceSignature(ASYNC_OPERATION, GEOPOSITION_SIGNATURE));
    private static final UUID GEOPOSITION_COMPLETED =
            WinRt.parameterizedIid(WinRt.interfaceSignature(COMPLETED_HANDLER, GEOPOSITION_SIGNATURE));
    private static final UUID POSITION_CHANGED_HANDLER = WinRt.parameterizedIid(WinRt.interfaceSignature(
            TYPED_EVENT_HANDLER, GEOLOCATOR_SIGNATURE,
            WinRt.classSignature("Windows.Devices.Geolocation.PositionChangedEventArgs", POSITION_CHANGED)));
    private static final UUID STATUS_CHANGED_HANDLER = WinRt.parameterizedIid(WinRt.interfaceSignature(
            TYPED_EVENT_HANDLER, GEOLOCATOR_SIGNATURE,
            WinRt.classSignature("Windows.Devices.Geolocation.StatusChangedEventArgs", STATUS_CHANGED)));

    private static final int SET_DESIRED_ACCURACY = 7;
    private static final int SET_REPORT_INTERVAL = 11;
    private static final int GET_POSITION_WITHIN = 14;
    private static final int ADD_POSITION_CHANGED = 15;
    private static final int REMOVE_POSITION_CHANGED = 16;
    private static final int ADD_STATUS_CHANGED = 17;
    private static final int REMOVE_STATUS_CHANGED = 18;
    private static final int SET_COMPLETED = 6;
    private static final int GET_RESULTS = 8;
    private static final int GET_COORDINATE = 6;
    private static final int GET_LATITUDE = 6;
    private static final int GET_LONGITUDE = 7;
    private static final int GET_ACCURACY = 9;
    private static final int GET_TIMESTAMP = 13;
    private static final int GET_POINT = 6;
    private static final int GET_POINT_POSITION = 6;
    private static final int GET_ALTITUDE_REFERENCE = 8;
    private static final int GET_EVENT_POSITION = 6;
    private static final int GET_EVENT_STATUS = 6;

    private static final int HIGH_ACCURACY = 1;
    private static final int DEFAULT_ACCURACY = 0;
    private static final int ELLIPSOID = 2;
    private static final int STATUS_DISABLED = 3;
    private static final int STATUS_NOT_AVAILABLE = 5;
    private static final int ACCESS_DENIED = 0x80070005;
    private static final int TIMED_OUT = 0x800705B4;
    private static final int REPORT_EVERY_MILLISECONDS = 1000;
    private static final long TICKS_PER_SECOND = 10_000_000L;
    private static final long TICKS_FROM_1601_TO_1970 = 116_444_736_000_000_000L;
    private static final Duration BEYOND_WINDOWS_OWN_TIMEOUT = Duration.ofSeconds(5);
    private static final MemoryLayout BASIC_GEOPOSITION = MemoryLayout.sequenceLayout(3, ValueLayout.JAVA_DOUBLE);

    private static final Map<Long, CompletableFuture<Integer>> COMPLETIONS = new ConcurrentHashMap<>();
    private static final Map<Long, LocationMoves> WATCHES = new ConcurrentHashMap<>();
    private static final AtomicLong NEXT_ID = new AtomicLong();
    private static final MemorySegment COMPLETED_METHODS = delegateMethods(GEOPOSITION_COMPLETED, "completed",
            MethodType.methodType(int.class, MemorySegment.class, MemorySegment.class, int.class),
            FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.JAVA_INT));
    private static final MemorySegment MOVED_METHODS = delegateMethods(POSITION_CHANGED_HANDLER, "moved",
            MethodType.methodType(int.class, MemorySegment.class, MemorySegment.class, MemorySegment.class),
            FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.ADDRESS));
    private static final MemorySegment STATUS_METHODS = delegateMethods(STATUS_CHANGED_HANDLER, "statusChanged",
            MethodType.methodType(int.class, MemorySegment.class, MemorySegment.class, MemorySegment.class),
            FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.ADDRESS));
    private static final WinRt WIN_RT = new WinRt();

    @Override
    public Position read(LocationRequest asked, Duration timeout) {
        requireSwitchedOn();
        WIN_RT.enterApartment();
        MemorySegment geolocator = geolocatorFor(asked);
        MemorySegment operation = MemorySegment.NULL;
        long id = NEXT_ID.incrementAndGet();
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment started = arena.allocate(ValueLayout.ADDRESS);
            long ticks = timeout.toMillis() * (TICKS_PER_SECOND / 1000);
            WinRt.check(WIN_RT.invoke(geolocator, GET_POSITION_WITHIN,
                    List.of(ValueLayout.JAVA_LONG, ValueLayout.JAVA_LONG, ValueLayout.ADDRESS), 0L, ticks, started),
                    "asking for the position");
            operation = WIN_RT.query(started.get(ValueLayout.ADDRESS, 0), GEOPOSITION_OPERATION);
            WIN_RT.release(started.get(ValueLayout.ADDRESS, 0));
            CompletableFuture<Integer> finished = new CompletableFuture<>();
            COMPLETIONS.put(id, finished);
            MemorySegment completed = SingleThreadCallback.windows().handOver(COMPLETED_METHODS, GEOPOSITION_COMPLETED, id);
            try {
                WinRt.check(WIN_RT.invoke(operation, SET_COMPLETED, List.of(ValueLayout.ADDRESS), completed),
                        "hearing the position");
            } finally {
                WIN_RT.release(completed);
            }
            finished.get(timeout.plus(BEYOND_WINDOWS_OWN_TIMEOUT).toMillis(), TimeUnit.MILLISECONDS);
            MemorySegment result = arena.allocate(ValueLayout.ADDRESS);
            int answered = WIN_RT.invoke(operation, GET_RESULTS, List.of(ValueLayout.ADDRESS), result);
            failUnlessFound(answered);
            MemorySegment geoposition = result.get(ValueLayout.ADDRESS, 0);
            try {
                return positionOf(geoposition);
            } finally {
                WIN_RT.release(geoposition);
            }
        } catch (TimeoutException late) {
            throw new TimedOut();
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new TimedOut();
        } catch (ExecutionException unexpected) {
            throw new Unreachable(String.valueOf(unexpected.getCause()));
        } catch (WinRt.Failure failed) {
            throw new Unreachable("location is unavailable: " + failed.getMessage());
        } finally {
            COMPLETIONS.remove(id);
            WIN_RT.release(operation);
            WIN_RT.release(geolocator);
        }
    }

    @Override
    public LocationWatch watch(LocationRequest asked, LocationMoves moves) {
        requireSwitchedOn();
        WIN_RT.enterApartment();
        MemorySegment geolocator = geolocatorFor(asked);
        long id = NEXT_ID.incrementAndGet();
        try (Arena arena = Arena.ofConfined()) {
            WinRt.check(WIN_RT.invoke(geolocator, SET_REPORT_INTERVAL, List.of(ValueLayout.JAVA_INT),
                    REPORT_EVERY_MILLISECONDS), "setting how often moves are heard");
            WATCHES.put(id, moves);
            MemorySegment moveToken = arena.allocate(ValueLayout.JAVA_LONG);
            MemorySegment statusToken = arena.allocate(ValueLayout.JAVA_LONG);
            addHandler(geolocator, ADD_STATUS_CHANGED, STATUS_METHODS, STATUS_CHANGED_HANDLER, id, statusToken,
                    "hearing location switched off");
            addHandler(geolocator, ADD_POSITION_CHANGED, MOVED_METHODS, POSITION_CHANGED_HANDLER, id, moveToken,
                    "hearing moves");
            long moving = moveToken.get(ValueLayout.JAVA_LONG, 0);
            long status = statusToken.get(ValueLayout.JAVA_LONG, 0);
            return () -> {
                WIN_RT.invoke(geolocator, REMOVE_POSITION_CHANGED, List.of(ValueLayout.JAVA_LONG), moving);
                WIN_RT.invoke(geolocator, REMOVE_STATUS_CHANGED, List.of(ValueLayout.JAVA_LONG), status);
                WATCHES.remove(id);
                WIN_RT.release(geolocator);
            };
        } catch (WinRt.Failure failed) {
            WATCHES.remove(id);
            WIN_RT.release(geolocator);
            throw new Unreachable("location is unavailable: " + failed.getMessage());
        }
    }

    private static void addHandler(MemorySegment geolocator, int slot, MemorySegment methods, UUID handler, long id,
                                   MemorySegment token, String what) {
        MemorySegment proxy = SingleThreadCallback.windows().handOver(methods, handler, id);
        try {
            WinRt.check(WIN_RT.invoke(geolocator, slot, List.of(ValueLayout.ADDRESS, ValueLayout.ADDRESS), proxy, token),
                    what);
        } finally {
            WIN_RT.release(proxy);
        }
    }

    private static MemorySegment geolocatorFor(LocationRequest asked) {
        MemorySegment made = WIN_RT.activate(GEOLOCATOR);
        try {
            MemorySegment geolocator = WIN_RT.query(made, GEOLOCATOR_INTERFACE);
            WinRt.check(WIN_RT.invoke(geolocator, SET_DESIRED_ACCURACY, List.of(ValueLayout.JAVA_INT),
                    asked.precision() == LocationPrecision.FINE ? HIGH_ACCURACY : DEFAULT_ACCURACY),
                    "asking for the accuracy");
            return geolocator;
        } finally {
            WIN_RT.release(made);
        }
    }

    private static void requireSwitchedOn() {
        if (isDenied(WindowsRegistry.readMachine(CONSENT, "Value")) || isDenied(WindowsRegistry.read(CONSENT, "Value"))) {
            throw new Unreachable(LOCATION_IS_OFF);
        }
        if (isDenied(WindowsRegistry.read(DESKTOP_APPS_CONSENT, "Value"))) {
            throw new RefusedByUser();
        }
    }

    private static boolean isDenied(Optional<String> consent) {
        return consent.filter(DENY::equals).isPresent();
    }

    private static void failUnlessFound(int answered) {
        if (answered == TIMED_OUT) {
            throw new TimedOut();
        }
        if (answered == ACCESS_DENIED) {
            requireSwitchedOn();
            throw new RefusedByUser();
        }
        WinRt.check(answered, "reading the position");
    }

    private static Position positionOf(MemorySegment geoposition) {
        MemorySegment coordinate = objectFrom(geoposition, GET_COORDINATE);
        try (Arena arena = Arena.ofConfined()) {
            return new Position(number(coordinate, GET_LATITUDE, arena), number(coordinate, GET_LONGITUDE, arena),
                    number(coordinate, GET_ACCURACY, arena), heightAboveEllipsoid(coordinate),
                    timeOf(coordinate, arena), LocationPrecision.FINE);
        } finally {
            WIN_RT.release(coordinate);
        }
    }

    private static OptionalDouble heightAboveEllipsoid(MemorySegment coordinate) {
        List<MemorySegment> held = new ArrayList<>();
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment withPoint = held(held, WIN_RT.query(coordinate, COORDINATE_WITH_POINT));
            MemorySegment point = held(held, objectFrom(withPoint, GET_POINT));
            MemorySegment shape = held(held, WIN_RT.query(point, GEOSHAPE));
            MemorySegment reference = arena.allocate(ValueLayout.JAVA_INT);
            WinRt.check(WIN_RT.invoke(shape, GET_ALTITUDE_REFERENCE, List.of(ValueLayout.ADDRESS), reference),
                    "reading the altitude's reference");
            if (reference.get(ValueLayout.JAVA_INT, 0) != ELLIPSOID) {
                return OptionalDouble.empty();
            }
            MemorySegment geopoint = held(held, WIN_RT.query(point, GEOPOINT));
            MemorySegment position = arena.allocate(BASIC_GEOPOSITION);
            WinRt.check(WIN_RT.invoke(geopoint, GET_POINT_POSITION, List.of(ValueLayout.ADDRESS), position),
                    "reading the point");
            return OptionalDouble.of(position.getAtIndex(ValueLayout.JAVA_DOUBLE, 2));
        } catch (WinRt.Failure noPoint) {
            return OptionalDouble.empty();
        } finally {
            held.forEach(WIN_RT::release);
        }
    }

    private static MemorySegment held(List<MemorySegment> held, MemorySegment object) {
        held.add(object);
        return object;
    }

    private static ZonedDateTime timeOf(MemorySegment coordinate, Arena arena) {
        MemorySegment ticks = arena.allocate(ValueLayout.JAVA_LONG);
        WinRt.check(WIN_RT.invoke(coordinate, GET_TIMESTAMP, List.of(ValueLayout.ADDRESS), ticks), "reading the time");
        long sinceEpoch = ticks.get(ValueLayout.JAVA_LONG, 0) - TICKS_FROM_1601_TO_1970;
        return ZonedDateTime.ofInstant(Instant.ofEpochSecond(Math.floorDiv(sinceEpoch, TICKS_PER_SECOND),
                Math.floorMod(sinceEpoch, TICKS_PER_SECOND) * 100), ZoneId.systemDefault());
    }

    private static double number(MemorySegment object, int slot, Arena arena) {
        MemorySegment answer = arena.allocate(ValueLayout.JAVA_DOUBLE);
        WinRt.check(WIN_RT.invoke(object, slot, List.of(ValueLayout.ADDRESS), answer), "reading the position");
        return answer.get(ValueLayout.JAVA_DOUBLE, 0);
    }

    private static MemorySegment objectFrom(MemorySegment object, int slot) {
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment answer = arena.allocate(ValueLayout.ADDRESS);
            WinRt.check(WIN_RT.invoke(object, slot, List.of(ValueLayout.ADDRESS), answer), "reading the position");
            return answer.get(ValueLayout.ADDRESS, 0);
        }
    }

    private static MemorySegment delegateMethods(UUID handler, String name, MethodType type, FunctionDescriptor shape) {
        try {
            List<MemorySegment> methods = new ArrayList<>(WinRt.unknownMethods(Set.of(handler)));
            methods.add(WinRt.upcall(MethodHandles.lookup().findStatic(WindowsLocation.class, name, type), shape));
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

    private static int moved(MemorySegment self, MemorySegment geolocator, MemorySegment changed) {
        LocationMoves moves = WATCHES.get(SingleThreadCallback.readId(self));
        if (moves == null) {
            return WinRt.OK;
        }
        try {
            MemorySegment geoposition = objectFrom(changed, GET_EVENT_POSITION);
            try {
                moves.moved(positionOf(geoposition));
            } finally {
                WIN_RT.release(geoposition);
            }
        } catch (WinRt.Failure unreadable) {
            moves.lost("location is unavailable: " + unreadable.getMessage());
        }
        return WinRt.OK;
    }

    private static int statusChanged(MemorySegment self, MemorySegment geolocator, MemorySegment changed) {
        LocationMoves moves = WATCHES.get(SingleThreadCallback.readId(self));
        if (moves == null) {
            return WinRt.OK;
        }
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment status = arena.allocate(ValueLayout.JAVA_INT);
            WinRt.check(WIN_RT.invoke(changed, GET_EVENT_STATUS, List.of(ValueLayout.ADDRESS), status),
                    "reading the status");
            int now = status.get(ValueLayout.JAVA_INT, 0);
            if (now == STATUS_DISABLED || now == STATUS_NOT_AVAILABLE) {
                moves.lost(LOCATION_IS_OFF);
            }
        } catch (WinRt.Failure unreadable) {
            moves.lost("location is unavailable: " + unreadable.getMessage());
        }
        return WinRt.OK;
    }
}
