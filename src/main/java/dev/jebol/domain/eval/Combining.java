package dev.jebol.domain.eval;

import dev.jebol.domain.value.AnyStringValue;
import dev.jebol.domain.value.AnyWordValue;
import dev.jebol.domain.value.BitwiseOperation;
import dev.jebol.domain.value.EvaluationFailure;
import dev.jebol.domain.value.IntegerValue;
import dev.jebol.domain.value.Raised;
import dev.jebol.domain.value.Value;
import dev.jebol.domain.value.sets.MembersKept;
import dev.jebol.domain.value.sets.SetOperation;

import java.util.Optional;
import java.util.function.BiPredicate;

public final class Combining {

    private static final int EVERY_MEMBER_ON_ITS_OWN = 1;

    private Combining() {
    }

    public static Value combineBitwise(Value left, Value right, BitwiseOperation operation) {
        return left.combineBitwise(right, operation);
    }

    public static Value sets(Value first, Value second, SetOperation how) {
        return sets(first, second, how, false, Optional.empty());
    }

    public static Value sets(
            Value first, Value second, SetOperation how, boolean mindingCase, Optional<Value> recordSize) {

        if (first.datatype() != second.datatype()) {
            throw Raised.differentKindsOfSet(first, second);
        }
        int stride = recordSize.map(Combining::readRecordSize).orElse(EVERY_MEMBER_ON_ITS_OWN);
        return first.asSetWith(second, new MembersKept(how, stride, chooseComparison(first, mindingCase)), mindingCase);
    }

    private static int readRecordSize(Value asked) {
        if (!(asked instanceof IntegerValue size)) {
            return EVERY_MEMBER_ON_ITS_OWN;
        }
        if (size.magnitude() < EVERY_MEMBER_ON_ITS_OWN || size.magnitude() > Integer.MAX_VALUE) {
            throw Raised.of(EvaluationFailure.OUT_OF_RANGE, size);
        }
        return (int) size.magnitude();
    }

    private static BiPredicate<Value, Value> chooseComparison(Value set, boolean mindingCase) {
        if (mindingCase) {
            return Combining::isSameMemberMindingCase;
        }
        return set instanceof AnyStringValue ? Comparison::areAlikeInText : Combining::isSameMember;
    }

    private static boolean isSameMember(Value kept, Value given) {
        return given instanceof AnyWordValue && kept instanceof AnyWordValue
                ? Comparison.areLooselyEqual(given, kept)
                : given.datatype() == kept.datatype() && Comparison.areLooselyEqual(given, kept);
    }

    private static boolean isSameMemberMindingCase(Value left, Value right) {
        return left instanceof AnyWordValue first && right instanceof AnyWordValue second
                ? first.spelling().equals(second.spelling())
                : Comparison.areIdenticallyEqual(left, right);
    }

}
