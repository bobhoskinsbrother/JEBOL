package org.jebol.domain.eval.natives;

import org.jebol.domain.eval.Encodings;
import org.jebol.domain.value.IntegerValue;
import org.jebol.domain.value.Raised;
import org.jebol.domain.value.Value;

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
