package dev.jebol.domain.eval.natives;

import dev.jebol.domain.eval.Encodings;
import dev.jebol.domain.value.IntegerValue;
import dev.jebol.domain.value.Raised;
import dev.jebol.domain.value.Value;

import java.util.List;
import java.util.Set;

public abstract class BinaryBaseNative extends EncodingNative {

    protected BinaryBaseNative(Encodings encodings) {
        super(encodings);
    }

    abstract Raised refuseUnknownBase(List<Value> arguments, Set<String> refinements);

    protected int readKnownBase(List<Value> arguments, Set<String> refinements) {
        long base = ((IntegerValue) arguments.get(1)).magnitude();
        if (base != (int) base || !Encodings.BASES.contains((int) base)) {
            throw refuseUnknownBase(arguments, refinements);
        }
        return (int) base;
    }
}
