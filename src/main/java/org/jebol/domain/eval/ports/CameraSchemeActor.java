package org.jebol.domain.eval.ports;

import org.jebol.domain.eval.Evaluator;
import org.jebol.domain.eval.GrantedServices;
import org.jebol.domain.eval.Postbox;
import org.jebol.domain.eval.QueriedFields;
import org.jebol.domain.eval.RefinedCallable;
import org.jebol.domain.host.CameraDevice;
import org.jebol.domain.host.CameraFrame;
import org.jebol.domain.host.CameraFrames;
import org.jebol.domain.host.CameraMode;
import org.jebol.domain.host.CameraPort;
import org.jebol.domain.host.CameraRequest;
import org.jebol.domain.host.CameraStream;
import org.jebol.domain.host.FrameSize;
import org.jebol.domain.host.HostService;
import org.jebol.domain.host.NewestFrame;
import org.jebol.domain.host.PausePort;
import org.jebol.domain.value.AnyDecimalValue;
import org.jebol.domain.value.AnyStringValue;
import org.jebol.domain.value.AnyWordValue;
import org.jebol.domain.value.BlockValue;
import org.jebol.domain.value.Context;
import org.jebol.domain.value.DecimalValue;
import org.jebol.domain.value.DefaultNative;
import org.jebol.domain.value.EndValue;
import org.jebol.domain.value.EvaluationFailure;
import org.jebol.domain.value.ImageStorage;
import org.jebol.domain.value.ImageValue;
import org.jebol.domain.value.IntegerValue;
import org.jebol.domain.value.JavaObjectValue;
import org.jebol.domain.value.Lists;
import org.jebol.domain.value.LogicValue;
import org.jebol.domain.value.NoneValue;
import org.jebol.domain.value.ObjectValue;
import org.jebol.domain.value.PairValue;
import org.jebol.domain.value.Parameter;
import org.jebol.domain.value.PortValue;
import org.jebol.domain.value.Raised;
import org.jebol.domain.value.SetWordValue;
import org.jebol.domain.value.StringValue;
import org.jebol.domain.value.TimeValue;
import org.jebol.domain.value.Value;
import org.jebol.domain.value.WordValue;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

public final class CameraSchemeActor extends DefaultNative implements ServesPortActions {

    private static final String ARGUMENT_NOTHING_CAN_FILL = "internal";
    private static final String SERVICE_WORD = "camera";
    private static final Duration TIMEOUT_UNLESS_SPEC_SAYS = Duration.ofSeconds(30);

    private record OpenCamera(CameraStream stream, NewestFrame newest) {
    }

    private final GrantedServices granted;

    public CameraSchemeActor(GrantedServices granted) {
        this.granted = granted;
        declare(BlockValue.of(List.of(NoneValue.none(), WordValue.of(ARGUMENT_NOTHING_CAN_FILL))),
                parametersAsWritten());
    }

    @Override
    public String nativeName() {
        return "the camera actor";
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        return List.of(Parameter.of(ARGUMENT_NOTHING_CAN_FILL, Set.of(EndValue.TYPE)));
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) -> {
            throw Raised.of(EvaluationFailure.CANNOT_USE, WordValue.of(nativeName()));
        };
    }

    @Override
    public Optional<Value> answers(String action, List<Value> arguments, Set<String> refinements, Evaluator evaluator) {
        if (!(arguments.get(0) instanceof PortValue port)) {
            return Optional.empty();
        }
        return Optional.of(switch (action) {
            case "read" -> read(port, evaluator);
            case "open" -> open(port, evaluator);
            case "close" -> close(port);
            case "copy" -> copyNewestFrame(port);
            case "query" -> query(port, arguments.get(1), evaluator);
            case "open?" -> LogicValue.of(findOpenCamera(port).isPresent());
            default -> throw Raised.of(EvaluationFailure.NO_PORT_ACTION, SetWordValue.of(action));
        });
    }

    private Value copyNewestFrame(PortValue port) {
        return findOpenCamera(port)
                .flatMap(open -> open.newest().newest())
                .<Value>map(CameraSchemeActor::convertToImage)
                .orElseGet(NoneValue::none);
    }

    private Value read(PortValue port, Evaluator evaluator) {
        Optional<OpenCamera> alreadyOpen = findOpenCamera(port);
        if (alreadyOpen.isPresent()) {
            return awaitImage(port, () -> alreadyOpen.orElseThrow().newest().awaitAny(readTimeout(port)));
        }
        CameraRequest asked = readRequest(port);
        CameraPort camera = evaluator.ports().camera();
        Duration timeout = readTimeout(port);
        return awaitImage(port, () -> startStill(port, () -> camera.still(asked, timeout, evaluator.ports().pause())));
    }

    private Value awaitImage(PortValue port, FrameAwaited awaited) {
        try {
            return convertToImage(awaited.await());
        } catch (NewestFrame.TimedOut timedOut) {
            throw Raised.of(EvaluationFailure.TIMEOUT, readPortReference(port));
        }
    }

    private CameraFrame startStill(PortValue port, FrameAwaited taken) {
        try {
            return taken.await();
        } catch (CameraPort.Unreachable unreachable) {
            throw refuseUnreachable(unreachable);
        } catch (CameraPort.RefusedByUser | CameraPort.NoSuchCamera | CameraPort.InUse cannotOpen) {
            throw refuseOpening(port, cannotOpen);
        }
    }

    private static Raised refuseUnreachable(CameraPort.Unreachable unreachable) {
        return Raised.saying(EvaluationFailure.NO_SERVICE, SERVICE_WORD + ": " + unreachable.getMessage(),
                StringValue.of(SERVICE_WORD));
    }

    private Raised refuseOpening(PortValue port, RuntimeException cannotOpen) {
        return Raised.of(EvaluationFailure.CANNOT_OPEN, readPortReference(port),
                StringValue.of(cannotOpen.getMessage()));
    }

    private Value open(PortValue port, Evaluator evaluator) {
        CameraRequest asked = readRequest(port);
        if (findOpenCamera(port).isPresent()) {
            throw Raised.of(EvaluationFailure.ALREADY_OPEN, readPortReference(port));
        }
        Postbox postbox = evaluator.postbox();
        PausePort pause = evaluator.ports().pause();
        CameraPort camera = evaluator.ports().camera();
        NewestFrame newest = camera.newestFrame(pause);
        AtomicBoolean readWaiting = new AtomicBoolean();
        CameraStream stream = startStream(port, () -> camera.open(asked, new CameraFrames() {

            @Override
            public void arrived(CameraFrame frame) {
                newest.offer(frame);
                if (readWaiting.compareAndSet(false, true)) {
                    postbox.post(port, "read", () -> readWaiting.set(false));
                    pause.wake();
                }
            }

            @Override
            public void lost(String because) {
                postbox.post(port, "error", () -> close(port));
                pause.wake();
            }
        }));
        port.setField("state", JavaObjectValue.of(new OpenCamera(stream, newest)));
        return port;
    }

    private CameraStream startStream(PortValue port, StreamStarted started) {
        try {
            return started.start();
        } catch (CameraPort.Unreachable unreachable) {
            throw refuseUnreachable(unreachable);
        } catch (CameraPort.RefusedByUser | CameraPort.NoSuchCamera | CameraPort.InUse cannotOpen) {
            throw refuseOpening(port, cannotOpen);
        }
    }

    private Value close(PortValue port) {
        findOpenCamera(port).ifPresent(open -> open.stream().stop());
        port.setField("state", NoneValue.none());
        return port;
    }

    private Value query(PortValue port, Value field, Evaluator evaluator) {
        if (!(field instanceof NoneValue)) {
            granted.require(HostService.CAMERA);
        }
        return new CameraFields(findOpenCamera(port).map(OpenCamera::stream), evaluator.ports().camera())
                .answer(field, evaluator);
    }

    private static final class CameraFields extends QueriedFields {

        private static final String DEVICES = "devices";
        private static final List<String> OPEN_FIELDS = List.of("id", "name", "facing", "size", "rate");

        private final Optional<CameraStream> open;
        private final CameraPort camera;

        CameraFields(Optional<CameraStream> open, CameraPort camera) {
            this.open = open;
            this.camera = camera;
        }

        @Override
        protected List<String> names() {
            List<String> names = new ArrayList<>(List.of(DEVICES));
            if (open.isPresent()) {
                names.addAll(OPEN_FIELDS);
            }
            return names;
        }

        @Override
        protected Optional<Value> findFieldNamed(String asked) {
            if (asked.equals(DEVICES)) {
                return Optional.of(BlockValue.of(camera.cameras().stream()
                        .<Value>map(device -> new ObjectValue(describe(device))).collect(Lists.snapshot())));
            }
            return open.flatMap(stream -> readOpenField(stream, asked));
        }

        private static Optional<Value> readOpenField(CameraStream stream, String asked) {
            CameraDevice device = stream.camera();
            CameraMode mode = stream.mode();
            return Optional.ofNullable(switch (asked) {
                case "id" -> IntegerValue.of(device.id());
                case "name" -> StringValue.of(device.name());
                case "facing" -> WordValue.of(device.facing().word());
                case "size" -> new PairValue(mode.size().width(), mode.size().height());
                case "rate" -> DecimalValue.of(mode.rate());
                default -> null;
            });
        }

        @Override
        protected String findFieldItAsksFor(AnyWordValue asked) {
            return asked.spelling();
        }

        @Override
        protected Value answerUnknownAlone(AnyWordValue asked) {
            throw cannotUse(asked, PortValue.TYPE);
        }

        private static Context describe(CameraDevice device) {
            Context fields = Context.root();
            fields.register("id", IntegerValue.of(device.id()));
            fields.register("name", StringValue.of(device.name()));
            fields.register("facing", WordValue.of(device.facing().word()));
            return fields;
        }
    }

    private Optional<OpenCamera> findOpenCamera(PortValue port) {
        return port.readFieldValue("state") instanceof JavaObjectValue held
                && held.held().orElse(null) instanceof OpenCamera open
                ? Optional.of(open)
                : Optional.empty();
    }

    private CameraRequest readRequest(PortValue port) {
        granted.require(HostService.CAMERA);
        CameraRequest asked = CameraRequest.fromWords(readWordsAfterScheme(port))
                .orElseThrow(() -> refuseSpec(port));
        Value size = readSpecField(port, "size");
        if (size instanceof PairValue(double wide, double high) && isWholeAndPositive(wide)
                && isWholeAndPositive(high)) {
            asked = asked.withSize(new FrameSize((int) wide, (int) high));
        } else if (!(size instanceof NoneValue)) {
            throw refuseSpec(port);
        }
        Value rate = readSpecField(port, "rate");
        if (rate instanceof IntegerValue(long whole) && whole > 0) {
            asked = asked.withRate(whole);
        } else if (rate instanceof AnyDecimalValue decimal && decimal.quantity() > 0) {
            asked = asked.withRate(decimal.quantity());
        } else if (!(rate instanceof NoneValue)) {
            throw refuseSpec(port);
        }
        return asked;
    }

    private static boolean isWholeAndPositive(double side) {
        return side >= 1 && side <= ImageStorage.LONGEST_SIDE && side == Math.rint(side);
    }

    private Raised refuseSpec(PortValue port) {
        return Raised.of(EvaluationFailure.INVALID_SPEC, readPortReference(port));
    }

    private List<String> readWordsAfterScheme(PortValue port) {
        List<String> words = new ArrayList<>();
        for (String field : List.of("host", "path", "target")) {
            if (readSpecField(port, field) instanceof AnyStringValue written) {
                Arrays.stream(written.form().split("/")).filter(word -> !word.isEmpty()).forEach(words::add);
            }
        }
        return words;
    }

    private Value readSpecField(PortValue port, String field) {
        return port.readFieldValue("spec") instanceof ObjectValue spec
                ? spec.readFieldValue(field)
                : NoneValue.none();
    }

    private Duration readTimeout(PortValue port) {
        return switch (readSpecField(port, "timeout")) {
            case IntegerValue(long seconds) -> Duration.ofSeconds(seconds);
            case AnyDecimalValue seconds -> Duration.ofNanos(Math.round(seconds.quantity() * 1e9));
            case TimeValue(long nanoseconds) -> Duration.ofNanos(nanoseconds);
            default -> TIMEOUT_UNLESS_SPEC_SAYS;
        };
    }

    private static ImageValue convertToImage(CameraFrame frame) {
        byte[] pixels = frame.redGreenBlueAlpha().clone();
        return new ImageValue(ImageStorage.holding(frame.size().width(), frame.size().height(), pixels), 1);
    }

    private Value readPortReference(PortValue port) {
        return readSpecField(port, "ref");
    }

    @FunctionalInterface
    private interface FrameAwaited {
        CameraFrame await();
    }

    @FunctionalInterface
    private interface StreamStarted {
        CameraStream start();
    }
}
