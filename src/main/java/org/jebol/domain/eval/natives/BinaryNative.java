package org.jebol.domain.eval.natives;

import org.jebol.domain.eval.Evaluator;
import org.jebol.domain.eval.RefinedCallable;
import org.jebol.domain.eval.bincode.BincodeContext;
import org.jebol.domain.eval.bincode.BincodeDialect;
import org.jebol.domain.eval.bincode.BincodeReader;
import org.jebol.domain.eval.bincode.BincodeWriter;
import org.jebol.domain.value.*;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.UnaryOperator;

public class BinaryNative extends DefaultNative {

    private static final long LARGEST_ROOM = 0xFFFF_FFFFL;

    @Override
    public String nativeName() {
        return "binary";
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        return List.of(
                Parameter.of("ctx", Set.of(ObjectValue.TYPE, BinaryValue.TYPE,
                        IntegerValue.TYPE, NoneValue.TYPE)),
                Parameter.belongTo("init", "spec",
                        Set.of(BinaryValue.TYPE, IntegerValue.TYPE, NoneValue.TYPE)),
                Parameter.belongTo("write", "data", Set.of(BinaryValue.TYPE, BlockValue.TYPE)),
                Parameter.belongTo("read", "code", Set.of(WordValue.TYPE, BlockValue.TYPE,
                        IntegerValue.TYPE, BinaryValue.TYPE)),
                Parameter.belongTo("into", "out", Set.of(BlockValue.TYPE)),
                Parameter.belongTo("with", "num", Set.of(IntegerValue.TYPE)));
    }

    @Override
    public Set<String> refinementsDeclaredApart() {
        return Set.of("init", "write", "read", "into", "with");
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) -> {
            UnaryOperator<Value> evaluate =
                    item -> evaluator.evaluateOrRaise(BlockValue.of(List.of(item)), context);
            BincodeContext bincode = openContext(arguments.get(0));
            if (arguments.get(0) instanceof ObjectValue) {
                refinementArgument("init", 0, arguments, refinements)
                        .ifPresent(spec -> bincode.restart(startingOctets(spec)));
            }
            refinementArgument("write", 0, arguments, refinements)
                    .ifPresent(data -> write(bincode, data, evaluate));
            Optional<Value> asked = refinementArgument("read", 0, arguments, refinements);
            if (asked.isEmpty()) {
                return bincode.held();
            }
            Optional<BlockValue> into = refinementArgument("into", 0, arguments, refinements)
                    .filter(BlockValue.class::isInstance).map(BlockValue.class::cast);
            Optional<Value> with = refinementArgument("with", 0, arguments, refinements)
                    .filter(IntegerValue.class::isInstance);
            return read(bincode, asked.get(), with, into, evaluate);
        };
    }

    private BincodeContext openContext(Value given) {
        return switch (given) {
            case ObjectValue existing -> new BincodeContext(existing);
            case BinaryValue buffer -> BincodeContext.onto(buffer);
            case IntegerValue room -> {
                requireRoom(room);
                yield BincodeContext.withBufferOfItsOwn();
            }
            default -> BincodeContext.withBufferOfItsOwn();
        };
    }

    private void requireRoom(IntegerValue room) {
        if (room.magnitude() != (int) room.magnitude()) {
            throw Raised.of(EvaluationFailure.OUT_OF_RANGE, room);
        }
        if (room.magnitude() < 0 || room.magnitude() == Integer.MAX_VALUE) {
            throw Raised.of(EvaluationFailure.NO_MEMORY);
        }
    }

    private byte[] startingOctets(Value spec) {
        if (spec instanceof IntegerValue(long room) && (room < 0 || room >= LARGEST_ROOM)) {
            throw Raised.of(EvaluationFailure.INVALID_ARG, spec);
        }
        return spec instanceof BinaryValue octets ? octets.octetsFromHere() : new byte[0];
    }

    private void write(BincodeContext bincode, Value data, UnaryOperator<Value> evaluate) {
        bincode.requireWritable();
        new BincodeWriter(bincode, new BincodeDialect(listItems(data), evaluate),
                this::setWord, () -> Instant.now().getEpochSecond()).write();
    }

    private Value read(BincodeContext bincode, Value asked, Optional<Value> with,
                       Optional<BlockValue> into, UnaryOperator<Value> evaluate) {
        if (asked instanceof IntegerValue && into.isPresent()) {
            throw Raised.of(EvaluationFailure.FEATURE_NA);
        }
        List<Value> codes = new ArrayList<>(listItems(asked));
        if (asked instanceof BlockValue) {
            if (codes.isEmpty()) {
                return NoneValue.none();
            }
            into.ifPresent(BlockValue::requireChangeable);
        }
        if (asked instanceof IntegerValue) {
            codes.add(0, WordValue.of("bytes"));
        }
        if (asked instanceof WordValue) {
            with.ifPresent(codes::add);
        }
        List<Value> values = new ArrayList<>();
        BlockCursor target = into.map(BlockCursor::new).orElse(null);
        Consumer<Value> keep = target == null ? values::add : target::insert;
        new BincodeReader(bincode, new BincodeDialect(codes, evaluate), this::setWord, keep).read();
        if (target != null) {
            return target.position();
        }
        if (asked instanceof BlockValue) {
            return BlockValue.of(values);
        }
        return values.isEmpty() ? NoneValue.none() : Lists.first(values);
    }

    private List<Value> listItems(Value given) {
        return given instanceof BlockValue block ? block.remaining() : List.of(given);
    }

    private void setWord(AnyWordValue word, Value value) {
        if (!word.isBound() || !word.binding().contains(word.canonical())) {
            throw Raised.wordNotBound(word);
        }
        ContextSlot slot = word.binding().findSlotFor(word.canonical());
        if (slot.isProtected()) {
            throw Raised.of(EvaluationFailure.LOCKED_WORD, word);
        }
        slot.setValue(value);
    }

    private static final class BlockCursor {

        private final BlockValue given;
        private int index;

        private BlockCursor(BlockValue given) {
            this.given = given;
            this.index = Math.min(given.index(), given.storage().length() + 1);
        }

        private void insert(Value value) {
            given.storage().insertAt(index, value);
            index++;
        }

        private Value position() {
            return given.atIndex(index);
        }
    }
}
