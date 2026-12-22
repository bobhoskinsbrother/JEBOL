package org.jebol.domain.eval;

import org.jebol.domain.value.AnyWordValue;
import org.jebol.domain.value.BitwiseOperation;
import org.jebol.domain.value.Raised;
import org.jebol.domain.value.Value;
import org.jebol.domain.value.sets.MembersKept;
import org.jebol.domain.value.sets.SetOperation;

public final class Combining {

    private Combining() {
    }

    public static Value combineBitwise(Value left, Value right, BitwiseOperation operation) {
        return left.combineBitwise(right, operation);
    }

    public static Value sets(Value first, Value second, SetOperation how) {
        return sets(first, second, how, false, 1);
    }

    public static Value sets(
            Value first, Value second, SetOperation how, boolean mindingCase, int stride) {

        if (first.datatype() != second.datatype()) {
            throw Raised.differentKindsOfSet(first, second);
        }
        return first.asSetWith(second, keep(how, mindingCase, stride), mindingCase);
    }

    private static MembersKept keep(
            SetOperation how, boolean mindingCase, int stride) {

        return new MembersKept(how, stride, mindingCase
                ? Combining::isSameMemberMindingCase
                : Combining::isSameMember);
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
