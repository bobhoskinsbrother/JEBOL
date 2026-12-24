package org.jebol.domain.value;

import java.util.LinkedHashSet;
import java.util.Set;

public final class Copying {

    public static final Set<Datatype> CODE_DATATYPES = listWhatCopyOfCodeCopies();

    public static final Set<Datatype> DEEP_COPY_DATATYPES = codeDatatypesAnd(MapValue.TYPE);

    public static final Set<Datatype> CLONE_DATATYPES =
            codeDatatypesAnd(MapValue.TYPE, FunctionValue.TYPE, ClosureValue.TYPE);

    public static final Set<Datatype> NOTHING_INSIDE = Set.of();

    private Copying() {
    }

    private static Set<Datatype> listWhatCopyOfCodeCopies() {
        Set<Datatype> copies = new LinkedHashSet<>(TypesetValue.ANY_BLOCK.members());
        copies.addAll(TypesetValue.ANY_STRING.members());
        copies.add(BinaryValue.TYPE);
        return Set.copyOf(copies);
    }

    private static Set<Datatype> codeDatatypesAnd(Datatype... others) {
        Set<Datatype> copies = new LinkedHashSet<>(CODE_DATATYPES);
        copies.addAll(Set.of(others));
        return Set.copyOf(copies);
    }
}
