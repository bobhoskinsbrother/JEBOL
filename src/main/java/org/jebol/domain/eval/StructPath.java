package org.jebol.domain.eval;

import org.jebol.domain.value.*;

/**
 * Reading and writing a struct through a path.
 *
 * <p>{@code PD_Struct} takes a word and nothing else -- "struct allows only
 * named field access (so far)" is the C's own comment -- so a number selects
 * nothing and is a bad path rather than an index.
 *
 * <p>Depth needs no special case here. A field of struct type answers a value
 * sharing the parent's bytes, so {@code s/pos/x: 22} is an ordinary write into
 * the struct the first step handed back, and it lands in the parent because
 * there is only one run of bytes underneath both.
 */
public final class StructPath {

    private StructPath() {
    }

    public static Value read(StructValue struct, Value selector) {
        return struct.valueOf(findFieldChosenBy(struct, selector));
    }

    public static void write(StructValue struct, Value selector, Value written) {
        try {
            struct.writeField(findFieldWritten(struct, selector), written);
        } catch (StructLayoutRefused refused) {
            throw Raised.cannotSet(selector);
        }
    }

    private static StructSpec.StructField findFieldWritten(StructValue struct, Value selector) {
        if (!(selector instanceof AnyWordValue asked)) {
            throw Raised.cannotSelect(selector);
        }
        return struct.findFieldCalled(asked.spelling())
                .orElseThrow(() -> Raised.cannotSet(asked));
    }

    private static StructSpec.StructField findFieldChosenBy(StructValue struct, Value selector) {
        if (!(selector instanceof AnyWordValue asked)) {
            throw Raised.cannotSelect(selector);
        }
        return struct.findFieldCalled(asked.spelling())
                .orElseThrow(() -> Raised.cannotSelect(asked));
    }
}
