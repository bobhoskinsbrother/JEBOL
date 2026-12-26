package dev.jebol.domain.value;

import dev.jebol.domain.value.sets.SetOperation;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

public final class TypesetActions {

    private static final List<TypesetValue> DEFINED_BY_LIBRARY = List.of(
            TypesetValue.IMMEDIATE, TypesetValue.COPYABLE, TypesetValue.INTERNAL);

    private final TypesetValue members;

    public TypesetActions(TypesetValue members) {
        this.members = members;
    }

    public TypesetValue complemented() {
        return TypesetValue.of(Catalogue.DATATYPES.selectWhere(each -> !members.holds(each)));
    }

    public boolean holds(Value asked) {
        return asked instanceof Datatype datatype && members.holds(datatype);
    }

    public TypesetValue combineWith(TypesetValue theirs, SetOperation how) {
        return TypesetValue.of(Catalogue.DATATYPES.selectWhere(
                each -> how.holdsWhen(members.holds(each), theirs.holds(each))));
    }

    public static Set<Datatype> listDatatypesNamedIn(AnyBlockValue spec) {
        Set<Datatype> found = new LinkedHashSet<>();
        for (Value item : spec.remaining()) {
            if (!addTypesNamedBy(item, found)) {
                throw Raised.of(EvaluationFailure.INVALID_ARG, item);
            }
        }
        return found;
    }

    public static boolean addTypesNamedBy(Value item, Set<Datatype> found) {
        if (item instanceof Datatype datatype) {
            found.add(datatype);
            return true;
        }
        if (item instanceof TypesetValue typeset) {
            found.addAll(typeset.members());
            return true;
        }
        return item instanceof WordValue word
                && findTypeNamedBy(word).filter(named -> addTypesNamedBy(named, found)).isPresent();
    }

    private static Optional<Value> findTypeNamedBy(WordValue word) {
        ContextSlot slot = word.binding().findSlotOrNone(word.canonical());
        if (slot != null && !(slot.value() instanceof UnsetValue)) {
            return Optional.of(slot.value()).filter(held -> !(held instanceof WordValue));
        }
        if (!word.spelling().endsWith("!")) {
            return Optional.empty();
        }
        return Catalogue.DATATYPES.findDatatypeNamed(word.spelling()).<Value>map(datatype -> datatype)
                .or(() -> Catalogue.DATATYPES.findTypesetNamed(word.spelling())
                        .filter(family -> !DEFINED_BY_LIBRARY.contains(family)));
    }
}
