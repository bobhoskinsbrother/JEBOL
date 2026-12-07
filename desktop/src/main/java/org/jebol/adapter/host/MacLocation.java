package org.jebol.adapter.host;

import org.jebol.domain.host.LocationMoves;
import org.jebol.domain.host.LocationPort;
import org.jebol.domain.host.LocationPrecision;
import org.jebol.domain.host.LocationRequest;
import org.jebol.domain.host.LocationWatch;
import org.jebol.domain.host.Position;

import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.SymbolLookup;
import java.lang.foreign.ValueLayout;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.Queue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Supplier;

@SuppressWarnings("restricted")
public final class MacLocation implements LocationPort {

    static final String FINE_LOCATION_PURPOSE = "JebolFineLocation";
    private static final String LOCATION_IS_OFF = "location is off";
    private static final long NOT_DETERMINED = 0;
    private static final long RESTRICTED = 1;
    private static final long DENIED = 2;
    private static final long WHEN_IN_USE = 4;
    private static final long REDUCED_ACCURACY = 1;
    private static final long ERROR_DENIED = 1;
    private static final double BEST_ACCURACY = -1.0;
    private static final double KILOMETRE_ACCURACY = 1000.0;
    private static final Duration TO_ANSWER_THE_USER = Duration.ofMinutes(5);
    private static final String DELEGATE_TYPES = "v@:@@";
    private static final FunctionDescriptor DELEGATE_METHOD = FunctionDescriptor.ofVoid(ValueLayout.ADDRESS,
            ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.ADDRESS);
    private static final FunctionDescriptor AUTHORISATION_METHOD = FunctionDescriptor.ofVoid(ValueLayout.ADDRESS,
            ValueLayout.ADDRESS, ValueLayout.ADDRESS);

    private final Optional<ObjC> objC;
    private final Optional<String> unreachable;
    private final Map<Long, Hearing> hearings = new ConcurrentHashMap<>();
    private final Queue<Runnable> forTheRunLoop = new ConcurrentLinkedQueue<>();
    private MemorySegment delegate = MemorySegment.NULL;
    private MemorySegment draining = MemorySegment.NULL;
    private MemorySegment fullAccuracyAnswered = MemorySegment.NULL;
    private CompletableFuture<Boolean> fullAccuracy = new CompletableFuture<>();
    private MemorySegment runLoop = MemorySegment.NULL;
    private MethodHandle performBlock;
    private MethodHandle wakeUp;
    private MemorySegment defaultMode;

    private interface Hearing {

        void moved(MemorySegment location);

        void failed(long code);

        void authorisationChanged();
    }

    private MacLocation(Optional<ObjC> objC, Optional<String> unreachable) {
        this.objC = objC;
        this.unreachable = unreachable;
    }

    public static MacLocation startedFor(String identity) {
        ObjC objC = new ObjC(List.of("Foundation", "CoreLocation"));
        String bundle = objC.read(objC.send(objC.send(objC.type("NSBundle"), "mainBundle"), "bundleIdentifier"));
        if (!bundle.equals(identity)) {
            return new MacLocation(Optional.empty(), Optional.of("a packaged app is needed: this process is "
                    + (bundle.isEmpty() ? "in no app bundle" : "the bundle " + bundle) + ", not " + identity));
        }
        MacLocation location = new MacLocation(Optional.of(objC), Optional.empty());
        location.startRunLoop();
        return location;
    }

    private void startRunLoop() {
        ObjC runtime = objC.orElseThrow();
        Linker linker = Linker.nativeLinker();
        SymbolLookup coreFoundation = SymbolLookup.libraryLookup(
                "/System/Library/Frameworks/CoreFoundation.framework/CoreFoundation", Arena.global());
        performBlock = linker.downcallHandle(coreFoundation.find("CFRunLoopPerformBlock").orElseThrow(),
                FunctionDescriptor.ofVoid(ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.ADDRESS));
        wakeUp = linker.downcallHandle(coreFoundation.find("CFRunLoopWakeUp").orElseThrow(),
                FunctionDescriptor.ofVoid(ValueLayout.ADDRESS));
        defaultMode = coreFoundation.find("kCFRunLoopDefaultMode").orElseThrow()
                .reinterpret(ValueLayout.ADDRESS.byteSize()).get(ValueLayout.ADDRESS, 0);
        MethodHandle current = linker.downcallHandle(coreFoundation.find("CFRunLoopGetCurrent").orElseThrow(),
                FunctionDescriptor.of(ValueLayout.ADDRESS));
        MethodHandle run = linker.downcallHandle(coreFoundation.find("CFRunLoopRun").orElseThrow(),
                FunctionDescriptor.ofVoid());
        draining = runtime.block(ObjC.upcall(bound("drain", MemorySegment.class), FunctionDescriptor.ofVoid(
                ValueLayout.ADDRESS)));
        fullAccuracyAnswered = runtime.block(ObjC.upcall(bound("fullAccuracyAnswered", MemorySegment.class,
                MemorySegment.class), FunctionDescriptor.ofVoid(ValueLayout.ADDRESS, ValueLayout.ADDRESS)));
        delegate = runtime.makeClass("JebolLocationDelegate", "CLLocationManagerDelegate", List.of(
                new ObjC.Method("locationManager:didUpdateLocations:", delegateMethod("didUpdateLocations"),
                        DELEGATE_TYPES),
                new ObjC.Method("locationManager:didFailWithError:", delegateMethod("didFail"), DELEGATE_TYPES),
                new ObjC.Method("locationManagerDidChangeAuthorization:", ObjC.upcall(bound(
                        "didChangeAuthorization", MemorySegment.class, MemorySegment.class, MemorySegment.class),
                        AUTHORISATION_METHOD), "v@:@")));
        CompletableFuture<MemorySegment> started = new CompletableFuture<>();
        Thread.ofPlatform().daemon().name("jebol-location").start(() -> {
            try {
                keepRunLoopAlive(runtime);
                started.complete((MemorySegment) current.invoke());
                run.invoke();
            } catch (Throwable stopped) {
                started.completeExceptionally(stopped);
            }
        });
        runLoop = started.join();
    }

    private void keepRunLoopAlive(ObjC runtime) {
        MemorySegment port = runtime.send(runtime.type("NSMachPort"), "port");
        runtime.send(runtime.send(runtime.type("NSRunLoop"), "currentRunLoop"), "addPort:forMode:", port,
                defaultMode);
    }

    @Override
    public Position read(LocationRequest asked, Duration timeout) {
        ObjC runtime = requireOn();
        CompletableFuture<Position> found = new CompletableFuture<>();
        LocationPrecision[] allowed = {asked.precision()};
        Manager manager = open(runtime, asked, new Hearing() {
            @Override
            public void moved(MemorySegment location) {
                found.complete(positionOf(runtime, location, allowed[0]));
            }

            @Override
            public void failed(long code) {
                if (code == ERROR_DENIED) {
                    found.completeExceptionally(new RefusedByUser());
                }
            }

            @Override
            public void authorisationChanged() {
            }
        });
        try {
            allowed[0] = manager.authorise(runtime, asked);
            onRunLoop(() -> runtime.send(manager.object(), "startUpdatingLocation"));
            return found.get(timeout.toMillis(), TimeUnit.MILLISECONDS);
        } catch (TimeoutException late) {
            throw new TimedOut();
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new TimedOut();
        } catch (ExecutionException failed) {
            throw failed.getCause() instanceof RuntimeException refused ? refused
                    : new Unreachable(String.valueOf(failed.getCause()));
        } finally {
            close(runtime, manager);
        }
    }

    @Override
    public LocationWatch watch(LocationRequest asked, LocationMoves moves) {
        ObjC runtime = requireOn();
        LocationPrecision[] allowed = {asked.precision()};
        Manager manager = open(runtime, asked, new Hearing() {
            @Override
            public void moved(MemorySegment location) {
                moves.moved(positionOf(runtime, location, allowed[0]));
            }

            @Override
            public void failed(long code) {
                if (code == ERROR_DENIED) {
                    moves.lost(whyLost(runtime));
                }
            }

            @Override
            public void authorisationChanged() {
                if (!isOn(runtime)) {
                    moves.lost(LOCATION_IS_OFF);
                }
            }
        });
        try {
            allowed[0] = manager.authorise(runtime, asked);
        } catch (RuntimeException refused) {
            close(runtime, manager);
            throw refused;
        }
        onRunLoop(() -> runtime.send(manager.object(), "startUpdatingLocation"));
        return () -> close(runtime, manager);
    }

    private record Manager(MemorySegment object, MacLocation location) {

        LocationPrecision authorise(ObjC runtime, LocationRequest asked) {
            long status = location.awaitDecided(runtime, this, asked);
            if (status == DENIED || status == RESTRICTED) {
                throw new RefusedByUser();
            }
            if (asked.always() && status == WHEN_IN_USE) {
                location.onRunLoop(() -> runtime.send(object, "requestAlwaysAuthorization"));
            }
            if (asked.precision() == LocationPrecision.COARSE) {
                return LocationPrecision.COARSE;
            }
            if (runtime.sendForNumber(object, "accuracyAuthorization") == REDUCED_ACCURACY) {
                location.askForFullAccuracy(runtime, this);
            }
            return runtime.sendForNumber(object, "accuracyAuthorization") == REDUCED_ACCURACY
                    ? LocationPrecision.COARSE : LocationPrecision.FINE;
        }
    }

    private ObjC requireOn() {
        unreachable.ifPresent(why -> {
            throw new Unreachable(why);
        });
        ObjC runtime = objC.orElseThrow();
        if (!isOn(runtime)) {
            throw new Unreachable(LOCATION_IS_OFF);
        }
        return runtime;
    }

    private static boolean isOn(ObjC runtime) {
        return runtime.sendForBoolean(runtime.type("CLLocationManager"), "locationServicesEnabled");
    }

    private static String whyLost(ObjC runtime) {
        return isOn(runtime) ? "the user refused location" : LOCATION_IS_OFF;
    }

    private Manager open(ObjC runtime, LocationRequest asked, Hearing hearing) {
        MemorySegment made = onRunLoop(() -> {
            MemorySegment manager = runtime.send(runtime.send(runtime.type("CLLocationManager"), "alloc"), "init");
            hearings.put(manager.address(), hearing);
            runtime.send(manager, "setDelegate:", delegate);
            return manager;
        });
        runtime.send(made, "setDesiredAccuracy:",
                asked.precision() == LocationPrecision.FINE ? BEST_ACCURACY : KILOMETRE_ACCURACY);
        return new Manager(made, this);
    }

    private void close(ObjC runtime, Manager manager) {
        onRunLoop(() -> {
            runtime.send(manager.object(), "stopUpdatingLocation");
            runtime.send(manager.object(), "setDelegate:", MemorySegment.NULL);
            hearings.remove(manager.object().address());
            runtime.send(manager.object(), "release");
            return manager.object();
        });
    }

    private long awaitDecided(ObjC runtime, Manager manager, LocationRequest asked) {
        long status = runtime.sendForNumber(manager.object(), "authorizationStatus");
        if (status != NOT_DETERMINED) {
            return status;
        }
        CompletableFuture<Long> decided = new CompletableFuture<>();
        Hearing hearing = hearings.get(manager.object().address());
        hearings.put(manager.object().address(), new Hearing() {
            @Override
            public void moved(MemorySegment location) {
                hearing.moved(location);
            }

            @Override
            public void failed(long code) {
                hearing.failed(code);
            }

            @Override
            public void authorisationChanged() {
                long now = runtime.sendForNumber(manager.object(), "authorizationStatus");
                if (now != NOT_DETERMINED) {
                    decided.complete(now);
                }
                hearing.authorisationChanged();
            }
        });
        onRunLoop(() -> runtime.send(manager.object(),
                asked.always() ? "requestAlwaysAuthorization" : "requestWhenInUseAuthorization"));
        try {
            return decided.get(TO_ANSWER_THE_USER.toMillis(), TimeUnit.MILLISECONDS);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new RefusedByUser();
        } catch (ExecutionException | TimeoutException unanswered) {
            throw new RefusedByUser();
        } finally {
            hearings.put(manager.object().address(), hearing);
        }
    }

    private synchronized void askForFullAccuracy(ObjC runtime, Manager manager) {
        fullAccuracy = new CompletableFuture<>();
        onRunLoop(() -> runtime.send(manager.object(),
                "requestTemporaryFullAccuracyAuthorizationWithPurposeKey:completion:",
                runtime.string(FINE_LOCATION_PURPOSE), fullAccuracyAnswered));
        try {
            fullAccuracy.get(TO_ANSWER_THE_USER.toMillis(), TimeUnit.MILLISECONDS);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        } catch (ExecutionException | TimeoutException unanswered) {
            fullAccuracy.cancel(false);
        }
    }

    private static Position positionOf(ObjC runtime, MemorySegment location, LocationPrecision allowed) {
        double[] coordinate = runtime.sendForTwoDecimals(location, "coordinate");
        double seconds = runtime.sendForDecimal(runtime.send(location, "timestamp"), "timeIntervalSince1970");
        OptionalDouble altitude = runtime.sendForDecimal(location, "verticalAccuracy") > 0
                ? OptionalDouble.of(runtime.sendForDecimal(location, "ellipsoidalAltitude")) : OptionalDouble.empty();
        long nanoseconds = Math.round(seconds * 1e9);
        return new Position(coordinate[0], coordinate[1], runtime.sendForDecimal(location, "horizontalAccuracy"),
                altitude, ZonedDateTime.ofInstant(Instant.ofEpochSecond(0, nanoseconds), ZoneId.systemDefault()),
                allowed);
    }

    private <T> T onRunLoop(Supplier<T> work) {
        CompletableFuture<T> done = new CompletableFuture<>();
        forTheRunLoop.add(() -> {
            try {
                done.complete(work.get());
            } catch (RuntimeException failed) {
                done.completeExceptionally(failed);
            }
        });
        try {
            performBlock.invoke(runLoop, defaultMode, draining);
            wakeUp.invoke(runLoop);
            return done.get();
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(interrupted);
        } catch (ExecutionException failed) {
            throw failed.getCause() instanceof RuntimeException thrown ? thrown
                    : new IllegalStateException(failed.getCause());
        } catch (Throwable unexpected) {
            throw new IllegalStateException(unexpected);
        }
    }

    private void drain(MemorySegment block) {
        Runnable next = forTheRunLoop.poll();
        while (next != null) {
            next.run();
            next = forTheRunLoop.poll();
        }
    }

    private void fullAccuracyAnswered(MemorySegment block, MemorySegment error) {
        fullAccuracy.complete(error.equals(MemorySegment.NULL));
    }

    private void didUpdateLocations(MemorySegment self, MemorySegment command, MemorySegment manager,
                                    MemorySegment locations) {
        Optional.ofNullable(hearings.get(manager.address())).ifPresent(hearing ->
                hearing.moved(objC.orElseThrow().send(locations, "lastObject")));
    }

    private void didFail(MemorySegment self, MemorySegment command, MemorySegment manager, MemorySegment error) {
        Optional.ofNullable(hearings.get(manager.address())).ifPresent(hearing ->
                hearing.failed(objC.orElseThrow().sendForNumber(error, "code")));
    }

    private void didChangeAuthorization(MemorySegment self, MemorySegment command, MemorySegment manager) {
        Optional.ofNullable(hearings.get(manager.address())).ifPresent(Hearing::authorisationChanged);
    }

    private MemorySegment delegateMethod(String name) {
        return ObjC.upcall(bound(name, MemorySegment.class, MemorySegment.class, MemorySegment.class,
                MemorySegment.class), DELEGATE_METHOD);
    }

    private MethodHandle bound(String name, Class<?>... parameters) {
        try {
            return MethodHandles.lookup().findVirtual(MacLocation.class, name,
                    MethodType.methodType(void.class, parameters)).bindTo(this);
        } catch (ReflectiveOperationException missing) {
            throw new IllegalStateException(missing);
        }
    }
}
