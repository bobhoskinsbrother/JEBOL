package org.jebol.domain.eval.ports;

import org.jebol.domain.eval.Evaluator;
import org.jebol.domain.eval.GrantedServices;
import org.jebol.domain.eval.Postbox;
import org.jebol.domain.eval.RefinedCallable;
import org.jebol.domain.host.HostService;
import org.jebol.domain.host.LocationMoves;
import org.jebol.domain.host.LocationPort;
import org.jebol.domain.host.LocationRequest;
import org.jebol.domain.host.LocationWatch;
import org.jebol.domain.host.PausePort;
import org.jebol.domain.host.Position;
import org.jebol.domain.value.AnyDecimalValue;
import org.jebol.domain.value.AnyStringValue;
import org.jebol.domain.value.BlockValue;
import org.jebol.domain.value.Context;
import org.jebol.domain.value.DateValue;
import org.jebol.domain.value.DecimalValue;
import org.jebol.domain.value.DefaultNative;
import org.jebol.domain.value.EndValue;
import org.jebol.domain.value.EvaluationFailure;
import org.jebol.domain.value.IntegerValue;
import org.jebol.domain.value.JavaObjectValue;
import org.jebol.domain.value.LogicValue;
import org.jebol.domain.value.NoneValue;
import org.jebol.domain.value.ObjectValue;
import org.jebol.domain.value.Parameter;
import org.jebol.domain.value.PortValue;
import org.jebol.domain.value.Raised;
import org.jebol.domain.value.SetWordValue;
import org.jebol.domain.value.StringValue;
import org.jebol.domain.value.TimeValue;
import org.jebol.domain.value.Value;
import org.jebol.domain.value.WordValue;

import java.time.Duration;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;

public final class LocationSchemeActor extends DefaultNative implements ServesPortActions {

    private static final String ARGUMENT_NOTHING_CAN_FILL = "internal";
    private static final String SERVICE_WORD = "location";
    private static final String ALWAYS_SERVICE_WORDS = "location-always";
    private static final Duration TIMEOUT_UNLESS_SPEC_SAYS = Duration.ofSeconds(30);

    private final GrantedServices granted;

    public LocationSchemeActor(GrantedServices granted) {
        this.granted = granted;
        declare(BlockValue.of(List.of(NoneValue.none(), WordValue.of(ARGUMENT_NOTHING_CAN_FILL))),
                parametersAsWritten());
    }

    @Override
    public String nativeName() {
        return "the location actor";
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
        if (!(arguments.getFirst() instanceof PortValue port)) {
            return Optional.empty();
        }
        return Optional.of(switch (action) {
            case "read" -> read(port, evaluator);
            case "open" -> open(port, evaluator);
            case "close" -> close(port);
            case "open?" -> LogicValue.of(watchBehind(port).isPresent());
            default -> throw Raised.of(EvaluationFailure.NO_PORT_ACTION, SetWordValue.of(action));
        });
    }

    private Value read(PortValue port, Evaluator evaluator) {
        LocationRequest asked = requestNamedBy(port);
        try {
            return positionAsObject(evaluator.ports().location().read(asked, timeoutOf(port)));
        } catch (LocationPort.Unreachable unreachable) {
            throw noService(asked, unreachable);
        } catch (LocationPort.RefusedByUser refused) {
            throw Raised.of(EvaluationFailure.CANNOT_OPEN, portReference(port), StringValue.of(refused.getMessage()));
        } catch (LocationPort.TimedOut timedOut) {
            throw Raised.of(EvaluationFailure.TIMEOUT, portReference(port));
        }
    }

    private Value open(PortValue port, Evaluator evaluator) {
        LocationRequest asked = requestNamedBy(port);
        if (watchBehind(port).isPresent()) {
            throw Raised.of(EvaluationFailure.ALREADY_OPEN, portReference(port));
        }
        Postbox postbox = evaluator.postbox();
        PausePort pause = evaluator.ports().pause();
        try {
            LocationWatch watch = evaluator.ports().location().watch(asked, new LocationMoves() {

                @Override
                public void moved(Position position) {
                    postbox.post(port, "read", () -> port.setField("data", positionAsObject(position)));
                    pause.wake();
                }

                @Override
                public void lost(String because) {
                    postbox.post(port, "error", () -> close(port));
                    pause.wake();
                }
            });
            port.setField("state", JavaObjectValue.of(watch));
        } catch (LocationPort.Unreachable unreachable) {
            throw noService(asked, unreachable);
        } catch (LocationPort.RefusedByUser refused) {
            throw Raised.of(EvaluationFailure.CANNOT_OPEN, portReference(port), StringValue.of(refused.getMessage()));
        }
        return port;
    }

    private Value close(PortValue port) {
        watchBehind(port).ifPresent(LocationWatch::stop);
        forget(port);
        return port;
    }

    private void forget(PortValue port) {
        port.setField("state", NoneValue.none());
    }

    private Optional<LocationWatch> watchBehind(PortValue port) {
        return port.readFieldValue("state") instanceof JavaObjectValue held
                && held.held().orElse(null) instanceof LocationWatch watch
                ? Optional.of(watch)
                : Optional.empty();
    }

    private LocationRequest requestNamedBy(PortValue port) {
        granted.require(HostService.LOCATION);
        LocationRequest asked = LocationRequest.fromWords(wordsAfterScheme(port))
                .orElseThrow(() -> Raised.of(EvaluationFailure.INVALID_SPEC, portReference(port)));
        if (asked.always()) {
            granted.require(HostService.LOCATION_ALWAYS);
        }
        return asked;
    }

    private List<String> wordsAfterScheme(PortValue port) {
        List<String> words = new ArrayList<>();
        if (port.readFieldValue("spec") instanceof ObjectValue spec) {
            for (String field : List.of("host", "path", "target")) {
                if (spec.readFieldValue(field) instanceof AnyStringValue written) {
                    for (String word : written.form().split("/")) {
                        if (!word.isEmpty()) {
                            words.add(word);
                        }
                    }
                }
            }
        }
        return words;
    }

    private Duration timeoutOf(PortValue port) {
        Value written = port.readFieldValue("spec") instanceof ObjectValue spec
                ? spec.readFieldValue("timeout")
                : NoneValue.none();
        return switch (written) {
            case IntegerValue(long seconds) -> Duration.ofSeconds(seconds);
            case AnyDecimalValue seconds -> Duration.ofNanos(Math.round(seconds.quantity() * 1e9));
            case TimeValue(long nanoseconds) -> Duration.ofNanos(nanoseconds);
            default -> TIMEOUT_UNLESS_SPEC_SAYS;
        };
    }

    private Raised noService(LocationRequest asked, LocationPort.Unreachable unreachable) {
        String service = asked.always() ? ALWAYS_SERVICE_WORDS : SERVICE_WORD;
        return Raised.saying(EvaluationFailure.NO_SERVICE, service + ": " + unreachable.getMessage(),
                StringValue.of(service));
    }

    private static Value positionAsObject(Position position) {
        Context fields = Context.root();
        fields.register("latitude", DecimalValue.of(position.latitude()));
        fields.register("longitude", DecimalValue.of(position.longitude()));
        fields.register("accuracy", DecimalValue.of(position.accuracy()));
        fields.register("altitude", position.altitude().isPresent()
                ? DecimalValue.of(position.altitude().getAsDouble())
                : NoneValue.none());
        fields.register("time", dateWithZone(position.time()));
        fields.register("precision", WordValue.of(position.precision().word()));
        return new ObjectValue(fields);
    }

    private static DateValue dateWithZone(ZonedDateTime moment) {
        int offsetMinutes = moment.getOffset().getTotalSeconds() / 60;
        return new DateValue(moment.getYear(), moment.getMonthValue(), moment.getDayOfMonth(),
                Optional.of(TimeValue.ofNanoseconds(moment.toLocalTime().toNanoOfDay())),
                Optional.of(offsetMinutes));
    }

    private Value portReference(PortValue port) {
        return port.readFieldValue("spec") instanceof ObjectValue spec
                ? spec.readFieldValue("ref")
                : NoneValue.none();
    }
}
