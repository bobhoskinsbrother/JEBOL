package org.jebol.domain.eval;

import org.jebol.domain.value.*;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.function.UnaryOperator;

public final class EventPath {

    private static final List<String> MOLDED_FIELDS =
            List.of("type", "port", "gob", "offset", "key", "flags", "code", "data");

    private EventPath() {
    }

    public static boolean isFirstField(String field) {
        return field.equals(Lists.first(MOLDED_FIELDS));
    }

    public static Map<String, Value> readFields(EventValue event, Function<String, Value> systemPorts) {
        Map<String, Value> held = new LinkedHashMap<>();
        for (String field : MOLDED_FIELDS) {
            Value value = read(event, WordValue.of(field), systemPorts);
            if (!(value instanceof NoneValue)) {
                held.put(field, value);
            }
        }
        return held;
    }

    static Value read(EventValue event, Value selector, Function<String, Value> systemPorts) {
        if (!(selector instanceof WordValue asked)) {
            throw Raised.cannotSelect(selector);
        }
        return switch (asked.canonical()) {
            case "type" -> event.typeIndex() == 0
                    ? NoneValue.none()
                    : EventCatalogue.typeWordAt(event.typeIndex());
            case "port" -> findPortFor(event, systemPorts);
            case "window", "gob" -> attachedGob(event);
            case "offset" -> event.has(EventValue.Flag.HAS_XY)
                    ? PairValue.of(event.offsetX(), event.offsetY())
                    : NoneValue.none();
            case "key" -> event.readKey().orElseGet(NoneValue::none);
            case "flags" -> event.listRaisedFlagWords().isEmpty()
                    ? NoneValue.none()
                    : BlockValue.of(event.listRaisedFlagWords());
            case "code" -> event.has(EventValue.Flag.HAS_CODE)
                    ? event.readCode()
                    : NoneValue.none();
            case "data" -> heldData(event);
            default -> throw Raised.cannotSelect(asked);
        };
    }

    private static Value findPortFor(EventValue event, Function<String, Value> systemPorts) {
        return switch (event.model()) {
            case GUI -> systemPorts.apply("event");
            case PORT, MIDI, OBJECT -> event.attached();
            case CALLBACK -> systemPorts.apply("callback");
            case CONSOLE -> systemPorts.apply("input");
            case DEVICE -> refuseIoRequest();
        };
    }

    private static Value refuseIoRequest() {
        return NoneValue.none();
    }

    private static Value attachedGob(EventValue event) {
        if (event.model() != EventValue.Model.GUI
                || isADroppedFile(event)
                || !(event.attached() instanceof GobValue gob)) {
            return NoneValue.none();
        }
        return gob;
    }

    private static boolean isADroppedFile(EventValue event) {
        return event.has(EventValue.Flag.HAS_DATA) && !isAGesture(event);
    }

    private static boolean isAGesture(EventValue event) {
        return event.typeIndex() == EventCatalogue.ZOOM || event.typeIndex() == EventCatalogue.ROTATE;
    }

    private static Value heldData(EventValue event) {
        if (event.model() == EventValue.Model.PORT || isAGesture(event)) {
            return event.has(EventValue.Flag.HAS_DATA) ? event.carried() : NoneValue.none();
        }
        if (!event.has(EventValue.Flag.HAS_DATA) || !carriesData(event.typeIndex())) {
            return NoneValue.none();
        }
        return event.attached();
    }

    private static boolean carriesData(int typeIndex) {
        return typeIndex == EventCatalogue.DROP_FILE
                || typeIndex == EventCatalogue.BACK
                || typeIndex == EventCatalogue.FORWARD
                || typeIndex == EventCatalogue.JOB
                || typeIndex == EventCatalogue.ALARM;
    }

    static java.util.Optional<EventValue> write(
            EventValue event, String field, Value value) {

        return switch (field) {
            case "type" -> writeType(event, value);
            case "port" -> writePort(event, value);
            case "window", "gob" -> value instanceof GobValue gob
                    ? java.util.Optional.of(
                            event.withAttached(EventValue.Model.GUI, gob))
                    : java.util.Optional.empty();
            case "offset" -> writeOffset(event, value);
            case "key" -> writeKey(event, value);
            case "code" -> value instanceof IntegerValue(long magnitude)
                    ? java.util.Optional.of(event.withData(
                            (int) magnitude, EventValue.Flag.HAS_CODE))
                    : java.util.Optional.empty();
            default -> java.util.Optional.empty();
        };
    }

    private static java.util.Optional<EventValue> writeType(
            EventValue event, Value value) {

        if (!(value instanceof AnyWordValue eventType)
                || !(eventType instanceof WordValue || eventType instanceof LitWordValue)) {
            return java.util.Optional.empty();
        }
        return java.util.Optional.of(event.withType(
                EventCatalogue.findTypeIndexOf(eventType.canonical())
                        .orElseThrow(() -> Raised.of(EvaluationFailure.INVALID_ARG, eventType))));
    }

    private static java.util.Optional<EventValue> writePort(
            EventValue event, Value value) {

        if (value instanceof PortValue port) {
            return java.util.Optional.of(
                    event.withAttached(EventValue.Model.PORT, port));
        }
        if (value instanceof ObjectValue object) {
            return java.util.Optional.of(
                    event.withAttached(EventValue.Model.OBJECT, object));
        }
        if (value instanceof NoneValue) {
            return java.util.Optional.of(event.withModel(EventValue.Model.GUI));
        }
        return java.util.Optional.empty();
    }

    private static java.util.Optional<EventValue> writeOffset(
            EventValue event, Value value) {

        if (!(value instanceof PairValue(double x, double y))) {
            return java.util.Optional.empty();
        }
        return java.util.Optional.of(event.withData(
                EventValue.packedOffset(
                        asShortRaisingRatherThanTruncating(x),
                        asShortRaisingRatherThanTruncating(y)),
                EventValue.Flag.HAS_XY));
    }

    private static int asShortRaisingRatherThanTruncating(double half) {
        if (Math.abs(half) > EventValue.WIDEST_OFFSET_HALF) {
            throw Raised.of(EvaluationFailure.OUT_OF_RANGE, DecimalValue.of(half));
        }
        return (int) half;
    }

    private static java.util.Optional<EventValue> writeKey(
            EventValue event, Value value) {

        EventValue modelAndTypeChangeBeforeValueIsLookedAt =
                withModelAndTypeSetFirst(event);
        if (value instanceof CharacterValue(int codepoint)) {
            return java.util.Optional.of(
                    modelAndTypeChangeBeforeValueIsLookedAt.withData(
                            codepoint, EventValue.Flag.HAS_CODE));
        }
        if (value instanceof AnyWordValue keyWord
                && (keyWord instanceof WordValue || keyWord instanceof LitWordValue)) {
            java.util.Optional<Integer> at =
                    EventCatalogue.findKeyIndexOf(keyWord.canonical());
            return at.map(position ->
                    modelAndTypeChangeBeforeValueIsLookedAt.withDataKeepingFlags(
                            keepNamedKeyApartFromCharacters(position)));
        }
        return java.util.Optional.empty();
    }

    private static EventValue withModelAndTypeSetFirst(EventValue event) {
        EventValue withModelSet = event.withModel(EventValue.Model.GUI);
        return withModelSet.typeIndex() == 0
                ? withModelSet.withType(EventCatalogue.KEY)
                : withModelSet;
    }

    private static int keepNamedKeyApartFromCharacters(int position) {
        return (position + 1) << 16;
    }

    static EventValue fillFromSpec(EventValue start, List<Value> spec,
                                   java.util.function.UnaryOperator<Value> simpleValueOf) {

        EventValue built = start;
        for (int at = 0; at < spec.size(); at += 2) {
            Value name = spec.get(at);
            Value given = readValueAfterSetWord(spec, at);
            Value written = given.datatype() == UnsetValue.TYPE
                    ? NoneValue.none()
                    : simpleValueOf.apply(given);
            String field = name instanceof AnyWordValue asked ? asked.canonical() : "";
            java.util.Optional<EventValue> after = write(built, field, written);
            if (after.isEmpty()) {
                throw Raised.of(EvaluationFailure.BAD_FIELD_SET,
                        name, written.datatype());
            }
            built = after.orElseThrow();
        }
        return built;
    }

    private static Value readValueAfterSetWord(
            List<Value> spec, int at) {
        return at + 1 < spec.size() ? spec.get(at + 1) : NoneValue.none();
    }

    public static Value make(Value spec, UnaryOperator<Value> simpleValueOf) {
        if (spec instanceof EventValue already) {
            return already;
        }
        if (!(spec instanceof BlockValue block)) {
            throw Raised.of(EvaluationFailure.EXPECT_VAL, EventValue.TYPE, spec.datatype());
        }
        return fillFromSpec(
                makeClearedEvent(), block.remaining(), simpleValueOf);
    }

    private static EventValue makeClearedEvent() {
        return EventValue.fresh();
    }

}
