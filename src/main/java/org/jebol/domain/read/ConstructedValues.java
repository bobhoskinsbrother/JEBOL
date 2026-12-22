package org.jebol.domain.read;

import org.jebol.domain.value.AnyWordValue;
import org.jebol.domain.value.BlockValue;
import org.jebol.domain.value.Catalogue;
import org.jebol.domain.value.Construction;
import org.jebol.domain.value.Datatype;
import org.jebol.domain.value.Lists;
import org.jebol.domain.value.LogicValue;
import org.jebol.domain.value.NoneValue;
import org.jebol.domain.value.Raised;
import org.jebol.domain.value.StructValue;
import org.jebol.domain.value.UnsetValue;
import org.jebol.domain.value.Value;
import org.jebol.domain.value.VectorKind;
import org.jebol.domain.value.VectorSpec;
import org.jebol.domain.value.WordValue;

import java.util.List;
import java.util.Optional;

final class ConstructedValues {

    private final Construction construction;

    ConstructedValues(Construction construction) {
        this.construction = construction;
    }

    private static final class CannotConstruct extends RuntimeException {

        private static final long serialVersionUID = 1L;

        CannotConstruct() {
            super("malconstruct", null, false, false);
        }
    }

    Optional<Value> build(List<Value> contents) {
        try {
            return Optional.of(construct(contents));
        } catch (CannotConstruct refused) {
            return Optional.empty();
        }
    }

    private Value construct(List<Value> contents) {
        if (!startsWithWord(contents)) {
            throw new CannotConstruct();
        }
        WordValue leading = (WordValue) Lists.first(contents);
        Optional<Value> named = switch (leading.canonical()) {
            case "true" -> Optional.of(LogicValue.yes());
            case "false" -> Optional.of(LogicValue.answerNo());
            case "none" -> Optional.of(NoneValue.none());
            case "unset" -> Optional.of(UnsetValue.unset());
            default -> Optional.empty();
        };
        if (named.isPresent()) {
            return named.get();
        }
        if (namesVector(leading, contents.size())) {
            return VectorSpec.readConstruction(contents).orElseThrow(CannotConstruct::new);
        }
        Value resolved = findDatatypeNamed(leading);
        if (contents.size() == 1) {
            return resolved;
        }
        if (!(resolved instanceof Datatype datatype)) {
            throw new CannotConstruct();
        }
        return buildWith(datatype, contents.subList(1, contents.size()));
    }

    Value describeRefusal(List<Value> contents) {
        return startsWithWord(contents) || contents.isEmpty()
                ? BlockValue.of(contents)
                : Lists.first(contents);
    }

    private boolean startsWithWord(List<Value> contents) {
        return !contents.isEmpty() && Lists.first(contents) instanceof WordValue;
    }

    private Value buildWith(Datatype datatype, List<Value> contents) {
        try {
            return datatype.construct(contents, construction);
        } catch (Raised refused) {
            if (datatype == StructValue.TYPE) {
                throw refused;
            }
            throw new CannotConstruct();
        } catch (RuntimeException refused) {
            throw new CannotConstruct();
        }
    }

    private boolean namesVector(AnyWordValue leading, int howManyParts) {
        if ("vector!".equals(leading.canonical())) {
            return howManyParts > 1;
        }
        return VectorKind.findKindNamed(leading.spelling()).isPresent();
    }

    private Value findDatatypeNamed(AnyWordValue word) {
        if (!word.spelling().endsWith("!")) {
            throw new CannotConstruct();
        }
        Optional<Datatype> datatype = Catalogue.DATATYPES.findDatatypeNamed(word.spelling());
        if (datatype.isPresent()) {
            return datatype.get();
        }
        return Catalogue.DATATYPES.findTypesetNamed(word.spelling())
                .<Value>map(typeset -> typeset)
                .orElseThrow(CannotConstruct::new);
    }
}
