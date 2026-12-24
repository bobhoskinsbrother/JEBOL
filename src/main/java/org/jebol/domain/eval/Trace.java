package org.jebol.domain.eval;

import org.jebol.domain.host.OutputPort;
import org.jebol.domain.value.AnyBlockValue;
import org.jebol.domain.value.AnyFunctionValue;
import org.jebol.domain.value.AnyWordValue;
import org.jebol.domain.value.BlockValue;
import org.jebol.domain.value.ContextSlot;
import org.jebol.domain.value.Datatype;
import org.jebol.domain.value.ErrorValue;
import org.jebol.domain.value.EventValue;
import org.jebol.domain.value.GobValue;
import org.jebol.domain.value.HandleValue;
import org.jebol.domain.value.LogicValue;
import org.jebol.domain.value.ModuleValue;
import org.jebol.domain.value.Molder;
import org.jebol.domain.value.NoneValue;
import org.jebol.domain.value.ObjectValue;
import org.jebol.domain.value.PortValue;
import org.jebol.domain.value.RefinementValue;
import org.jebol.domain.value.StructValue;
import org.jebol.domain.value.TaskValue;
import org.jebol.domain.value.UnsetValue;
import org.jebol.domain.value.Value;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Supplier;

public final class Trace {

    public static final int EVERYTHING = 100_000;

    private static final int DEEPEST_INDENT = 10;

    private static final int SPACES_A_LEVEL = 3;

    private static final int OCTETS_OF_VALUE = 50;

    private static final int OCTETS_OF_RESULT = 50;

    private static final int OCTETS_OF_ARGUMENT = 20;

    private static final int OCTETS_OF_PARSE_INPUT = 60;

    private static final int ENOUGH_TO_CHOOSE_QUOTES = 200;

    private static final int KEPT_AT_MOST = 100_000;

    private static final int DROPPED_AT_ONCE = 2_000;

    private static final Set<Datatype> SHOWN_BY_TYPE_ALONE = Set.of(
            ObjectValue.TYPE, ModuleValue.TYPE, ErrorValue.TYPE, TaskValue.TYPE, PortValue.TYPE,
            GobValue.TYPE, EventValue.TYPE, HandleValue.TYPE, StructValue.TYPE);

    private final StringBuilder kept = new StringBuilder();

    private Supplier<OutputPort> output = OutputPort::discard;

    private Function<Value, AnyBlockValue> functionWords = callee -> BlockValue.of(List.of());

    private int level;
    private boolean callsOnly;
    private boolean keeping;
    private int callsOpenAtStart;

    public void writeTo(Supplier<OutputPort> port) {
        this.output = port;
    }

    public void readFunctionWordsWith(Function<Value, AnyBlockValue> reading) {
        this.functionWords = reading;
    }

    public boolean isOn() {
        return level > 0;
    }

    public void setLevel(int wanted, boolean functionsOnly, int callsOpen) {
        this.level = wanted;
        this.callsOnly = functionsOnly;
        this.callsOpenAtStart = callsOpen;
    }

    public void keepRatherThanPrint(boolean wanted) {
        if (!wanted) {
            kept.setLength(0);
        }
        this.keeping = wanted;
    }

    public void showLastAndStopTracing(int lines) {
        level = 0;
        output.get().writeError(keeping ? readLast(lines) : "backtrace not enabled\n");
    }

    private String readLast(int lines) {
        if (lines == -1) {
            return "";
        }
        int from = kept.length();
        for (int left = lines; left != 0 && from > 0; left--) {
            from = kept.lastIndexOf("\n", from - 2) + 1;
        }
        return kept.substring(from);
    }

    void showValue(int position, Value value, int callsOpen) {
        if (callsOnly || value instanceof AnyFunctionValue || !isWithinLevel(callsOpen)) {
            return;
        }
        String shown = indent(callsOpen) + padPosition(position) + ": " + moldOnOneLine(value, OCTETS_OF_VALUE);
        if (!(value instanceof AnyWordValue word) || !word.looksUpItsDeclaration()) {
            write(shown + "\n");
            return;
        }
        ContextSlot slot = word.findBoundSlotOrNone();
        write(slot == null ? shown : shown + " : " + describeHeldValue(slot.value()) + "\n");
    }

    void showCall(PendingCall call, List<Value> arguments, int callsOpen) {
        if (!isWithinLevel(callsOpen)) {
            return;
        }
        write(indent(callsOpen) + "--> " + call.nameInArgumentError()
                + (callsOnly ? describeArguments(call, arguments) : "") + "\n");
    }

    void showResult(PendingCall call, Value produced, int callsOpen) {
        if (!isWithinLevel(callsOpen)) {
            return;
        }
        write(indent(callsOpen) + "<-- " + call.nameInArgumentError() + " == "
                + moldWithoutRepeatedSpaces(produced, OCTETS_OF_RESULT) + "\n");
    }

    void showError(ErrorValue error, int callsOpen) {
        if (isWithinLevel(callsOpen)) {
            write(indent(callsOpen) + "**: error : " + moldField(error, "type") + " " + moldField(error, "id") + "\n");
        }
    }

    private static String moldField(ErrorValue error, String name) {
        return Molder.moldFlat(error.readField(name).orElseGet(NoneValue::none));
    }

    public void showParseStep(Value rule, String input, int callsOpen) {
        if (isWithinLevel(callsOpen)) {
            write(indent(callsOpen) + "Parse match: " + Molder.moldFlat(rule) + "\n");
            write(indent(callsOpen) + "Parse input: " + cutToOctets(input, OCTETS_OF_PARSE_INPUT) + "\n");
        }
    }

    private boolean isWithinLevel(int callsOpen) {
        int depth = callsOpen - callsOpenAtStart;
        return depth >= 0 && depth < level;
    }

    private String indent(int callsOpen) {
        return " ".repeat(SPACES_A_LEVEL * Math.min(callsOpen - callsOpenAtStart, DEEPEST_INDENT));
    }

    private static String padPosition(int position) {
        return position < 10 ? " " + position : String.valueOf(position);
    }

    private String describeHeldValue(Value held) {
        String type = held.datatype().literalSpelling();
        if (held instanceof AnyFunctionValue) {
            return type + " " + moldOnOneLine(functionWords.apply(held), OCTETS_OF_VALUE);
        }
        return SHOWN_BY_TYPE_ALONE.contains(held.datatype()) ? type : moldOnOneLine(held, OCTETS_OF_VALUE);
    }

    private String describeArguments(PendingCall call, List<Value> arguments) {
        StringBuilder described = new StringBuilder();
        for (Value each : fillFrame(call, arguments)) {
            boolean isFirst = described.length() == 0;
            described.append(' ').append(!isFirst && isUnsetOrNone(each)
                    ? "."
                    : moldWithoutRepeatedSpaces(each, OCTETS_OF_ARGUMENT));
        }
        return described.toString();
    }

    private List<Value> fillFrame(PendingCall call, List<Value> arguments) {
        List<Value> filled = new ArrayList<>();
        Iterator<Value> given = arguments.iterator();
        boolean granted = true;
        for (Value word : functionWords.apply(call.callee()).remaining()) {
            if (word instanceof RefinementValue refinement) {
                granted = call.refinements().contains(refinement.canonical());
                filled.add(granted ? LogicValue.yes() : NoneValue.none());
            } else {
                filled.add(granted && given.hasNext() ? given.next() : NoneValue.none());
            }
        }
        return filled;
    }

    private static boolean isUnsetOrNone(Value value) {
        return value instanceof UnsetValue || value instanceof NoneValue;
    }

    private static String moldOnOneLine(Value value, int octets) {
        return cutToOctets(moldAtLeast(value, ENOUGH_TO_CHOOSE_QUOTES), octets).replaceAll("\\p{Cntrl}", " ");
    }

    private static String moldWithoutRepeatedSpaces(Value value, int octets) {
        String whole = moldAtLeast(value, octets);
        String cut = cutToOctets(whole, octets);
        return (cut.length() < whole.length() ? cut + "..." : cut)
                .replaceAll("\\p{Cntrl}", " ")
                .replaceAll(" +", " ")
                .stripLeading();
    }

    private static String moldAtLeast(Value value, int octets) {
        return Molder.moldWithin(value, octets + 1, Molder::moldFlat);
    }

    private static String cutToOctets(String text, int octets) {
        int at = 0;
        int counted = 0;
        while (at < text.length()) {
            int code = text.codePointAt(at);
            counted += countOctets(code);
            if (counted > octets) {
                break;
            }
            at += Character.charCount(code);
        }
        return text.substring(0, at);
    }

    private static int countOctets(int code) {
        if (code < 0x80) {
            return 1;
        }
        if (code < 0x800) {
            return 2;
        }
        return code < 0x10000 ? 3 : 4;
    }

    private void write(String text) {
        if (!keeping) {
            output.get().writeError(text);
            return;
        }
        if (kept.length() >= KEPT_AT_MOST) {
            kept.delete(0, DROPPED_AT_ONCE);
        }
        kept.append(text);
    }
}
