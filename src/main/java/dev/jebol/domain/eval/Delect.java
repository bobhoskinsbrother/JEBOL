package dev.jebol.domain.eval;

import dev.jebol.domain.value.AnyBlockValue;
import dev.jebol.domain.value.AnyWordValue;
import dev.jebol.domain.value.BlockStorage;
import dev.jebol.domain.value.BlockValue;
import dev.jebol.domain.value.Context;
import dev.jebol.domain.value.ContextSlot;
import dev.jebol.domain.value.EvaluationFailure;
import dev.jebol.domain.value.LitWordValue;
import dev.jebol.domain.value.NoneValue;
import dev.jebol.domain.value.ObjectValue;
import dev.jebol.domain.value.ProtectedFromChange;
import dev.jebol.domain.value.Raised;
import dev.jebol.domain.value.Value;
import dev.jebol.domain.value.WordValue;

import java.util.List;
import java.util.Optional;

/**
 * DELECT: the parser every REBOL dialect is read by, DRAW, EFFECT, TEXT and
 * REBCODE alike. A command declares the <em>types</em> of its arguments rather
 * than their order, and each argument goes to whichever slot will take it, so
 * {@code cmd 3 a@b} answers {@code [cmd a@b 3]}.
 *
 * <p>Specified in {@code spec/dialect.allium}.
 */
public final class Delect {

    private static final int DEFAULT_COMMAND = 1;

    private static final int NOT_IN_DIALECT = 0;

    private enum Reading { COMPLETE, STOPPED_EARLY, REFUSED }

    private final Context dialect;

    private final List<ContextSlot> fields;

    private final AnyBlockValue input;

    private final BlockStorage output;

    private final boolean readsWholeBlock;

    private final DialectArguments arguments;

    private int nextInput;

    private int nextOutput;

    private boolean writesLitWords;

    private Delect(ObjectValue dialect, AnyBlockValue input, AnyBlockValue output,
            boolean readsWholeBlock, DialectArguments arguments) {

        this.dialect = dialect.context();
        this.fields = this.dialect.slots();
        this.input = input;
        this.output = output.storage();
        this.readsWholeBlock = readsWholeBlock;
        this.arguments = arguments;
        this.nextInput = input.index();
        this.nextOutput = output.index() - 1;
    }

    /**
     * Reads one command, or every command when asked for the whole block.
     * Answers the input standing after what was read, so a caller loops on it,
     * and none at the end so the loop has something to stop on.
     */
    public static Value read(ObjectValue dialect, AnyBlockValue input, AnyBlockValue output,
            boolean readsWholeBlock, DialectArguments arguments) {

        if (output.storage().isProtected()) {
            throw new ProtectedFromChange();
        }
        if (input.atTail()) {
            return NoneValue.none();
        }
        Delect reader = new Delect(dialect, input, output, readsWholeBlock, arguments);
        boolean understood = readsWholeBlock ? reader.readEveryCommand() : reader.readCommand();
        AnyBlockValue reached = input.atIndex(reader.nextInput);
        if (!understood) {
            throw Raised.of(EvaluationFailure.INVALID_ARG, reached);
        }
        return reached;
    }

    private boolean readEveryCommand() {
        clearOutput();
        boolean understood = true;
        while (understood && hasInputLeft()) {
            understood = readCommand();
        }
        return understood;
    }

    private boolean readCommand() {
        Value opening = input.storage().at(nextInput);
        writesLitWords |= opening instanceof LitWordValue;
        int command = startsCommand(opening) ? commandIndexFor((AnyWordValue) opening) : NOT_IN_DIALECT;
        if (command <= DEFAULT_COMMAND) {
            return readArguments(DEFAULT_COMMAND, 1) == Reading.COMPLETE;
        }
        return readArguments(command, countArgumentsAfter(nextInput)) != Reading.REFUSED;
    }

    private int countArgumentsAfter(int commandAt) {
        int ahead = commandAt + 1;
        while (ahead <= input.storage().length() && !isLaterCommand(input.storage().at(ahead))) {
            ahead++;
        }
        return ahead - commandAt - 1;
    }

    private boolean isLaterCommand(Value written) {
        return startsCommand(written) && commandIndexFor((AnyWordValue) written) > DEFAULT_COMMAND;
    }

    private static boolean startsCommand(Value written) {
        return written instanceof WordValue || written instanceof LitWordValue;
    }

    private Reading readArguments(int command, int howMany) {
        if (command > fields.size() || !(fields.get(command - 1).value() instanceof BlockValue block)) {
            return Reading.REFUSED;
        }
        int slotsDeclared = DialectSlots.countDeclared(block.remaining());
        if (!readsWholeBlock) {
            clearOutput();
        }
        output.append(nameCommand(fields.get(command - 1)));
        nextOutput++;
        boolean isDefault = command == DEFAULT_COMMAND;
        if (!isDefault) {
            nextInput++;
        }
        Reading reading = placeArguments(howMany, new DialectSlots(
                block.storage().snapshot(), output, nextOutput, isDefault, arguments));
        if (reading == Reading.COMPLETE) {
            if (!isDefault) {
                padOutputTo(Math.max(slotsDeclared, howMany) + 1);
            }
            nextOutput = output.length();
        }
        return reading;
    }

    private Reading placeArguments(int howMany, DialectSlots slots) {
        for (int taken = 0; taken < howMany; taken++) {
            Optional<Value> argument = readArgument(input.storage().at(nextInput));
            if (argument.isEmpty()) {
                return Reading.REFUSED;
            }
            if (!(argument.orElseThrow() instanceof NoneValue)) {
                DialectSlots.Placing placing = slots.place(argument.orElseThrow());
                nextOutput = slots.nextOutput();
                if (placing != DialectSlots.Placing.PLACED) {
                    return placing == DialectSlots.Placing.MALFORMED ? Reading.REFUSED : Reading.STOPPED_EARLY;
                }
            }
            nextInput++;
        }
        return Reading.COMPLETE;
    }

    private Optional<Value> readArgument(Value written) {
        return written instanceof WordValue word && commandIndexFor(word) != NOT_IN_DIALECT
                ? Optional.of(word)
                : arguments.evaluate(written);
    }

    private AnyWordValue nameCommand(ContextSlot field) {
        WordValue name = WordValue.of(field.spelling()).bindTo(dialect);
        return writesLitWords ? LitWordValue.of(name.spelling()).bindTo(dialect) : name;
    }

    private void padOutputTo(int length) {
        while (output.length() < length) {
            output.append(NoneValue.none());
        }
    }

    private void clearOutput() {
        while (output.length() > 0) {
            output.removeAt(output.length());
        }
    }

    private boolean hasInputLeft() {
        return nextInput <= input.storage().length();
    }

    private int commandIndexFor(AnyWordValue word) {
        for (int position = 0; position < fields.size(); position++) {
            ContextSlot field = fields.get(position);
            if (field.canonical().equals(word.canonical())) {
                return field.value() instanceof NoneValue ? -(position + 1) : position + 1;
            }
        }
        return NOT_IN_DIALECT;
    }
}
