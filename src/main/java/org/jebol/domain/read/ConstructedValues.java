package org.jebol.domain.read;

import org.jebol.domain.value.AnyWordValue;
import org.jebol.domain.value.BlockValue;
import org.jebol.domain.value.Catalogue;
import org.jebol.domain.value.ClosureValue;
import org.jebol.domain.value.Construction;
import org.jebol.domain.value.Datatype;
import org.jebol.domain.value.ErrorValue;
import org.jebol.domain.value.EvaluationFailure;
import org.jebol.domain.value.FunctionValue;
import org.jebol.domain.value.ImageValue;
import org.jebol.domain.value.Lists;
import org.jebol.domain.value.LogicValue;
import org.jebol.domain.value.MapValue;
import org.jebol.domain.value.NoneValue;
import org.jebol.domain.value.ObjectValue;
import org.jebol.domain.value.Raised;
import org.jebol.domain.value.StructValue;
import org.jebol.domain.value.TypesetValue;
import org.jebol.domain.value.UnsetValue;
import org.jebol.domain.value.Value;
import org.jebol.domain.value.VectorKind;
import org.jebol.domain.value.VectorSpec;
import org.jebol.domain.value.WordValue;

import java.util.List;
import java.util.Optional;
import java.util.Set;

final class ConstructedValues {

    private static final Set<Datatype> READ_FIRST_PART_ALONE = Set.of(
            MapValue.TYPE, ObjectValue.TYPE, TypesetValue.TYPE, Datatype.TYPE,
            FunctionValue.TYPE, ClosureValue.TYPE);

    private static final Set<Datatype> RAISE_ERRORS_OF_THEIR_OWN = Set.of(
            ImageValue.TYPE, FunctionValue.TYPE, ClosureValue.TYPE);

    private final Construction construction;

    ConstructedValues(Construction construction) {
        this.construction = construction;
    }

    sealed interface Outcome {

        record Built(Value value) implements Outcome { }

        record Refused(Value named) implements Outcome { }
    }

    private static final class CannotConstruct extends RuntimeException {

        private static final long serialVersionUID = 1L;

        private final transient Optional<Value> made;

        CannotConstruct() {
            this(Optional.empty());
        }

        CannotConstruct(Optional<Value> made) {
            super("malconstruct", null, false, false);
            this.made = made;
        }
    }

    Outcome build(List<Value> contents) {
        try {
            return new Outcome.Built(construct(contents));
        } catch (CannotConstruct refused) {
            return new Outcome.Refused(refused.made.orElseGet(() -> describeRefusal(contents)));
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
        return buildWith(datatype, contents.subList(1,
                READ_FIRST_PART_ALONE.contains(datatype) ? 2 : contents.size()));
    }

    private Value describeRefusal(List<Value> contents) {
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
            if (namesWhatWasMade(refused.error())) {
                throw new CannotConstruct(refused.error().subject());
            }
            if (RAISE_ERRORS_OF_THEIR_OWN.contains(datatype) && !isMalconstruct(refused.error())) {
                throw refused;
            }
            throw new CannotConstruct();
        } catch (RuntimeException refused) {
            throw new CannotConstruct();
        }
    }

    private boolean namesWhatWasMade(ErrorValue refusal) {
        return isMalconstruct(refusal) && !isWholeSpecRefused(refusal);
    }

    private boolean isMalconstruct(ErrorValue refusal) {
        return refusal.errorId().equals(EvaluationFailure.MALCONSTRUCT.errorId());
    }

    private boolean isWholeSpecRefused(ErrorValue refusal) {
        return isMalconstruct(refusal)
                && refusal.subject().filter(BlockValue.class::isInstance).isPresent();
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
