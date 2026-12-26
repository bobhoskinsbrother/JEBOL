package dev.jebol.domain.value;

import java.util.LinkedHashSet;
import java.util.Optional;
import java.util.Set;

/**
 * One parameter of a function's interface, derived from its spec block.
 *
 * <p>An empty {@code acceptedTypes} means the parameter accepts any value
 * except unset, which is what a spec word with no type block means: the C
 * gives a bare word {@code TS_VALUE}, every type but unset. A parameter that
 * really takes unset declares {@code any-type!}, which arrives here as the
 * full member set.
 */
public record Parameter(
        String name,
        ParameterKind kind,
        Set<Datatype> acceptedTypes,
        Optional<String> owningRefinement) {

    private static final Set<Datatype> NOTHING = Set.of(new Datatype("nothing") { });

    static final Set<Datatype> REFINEMENTS_SLOT =
            Set.of(NoneValue.TYPE, LogicValue.TYPE);

    public Parameter {
        if (name == null || name.isEmpty()) {
            throw new IllegalArgumentException("a parameter needs a name");
        }
        if (owningRefinement == null) {
            throw new IllegalArgumentException("owningRefinement is empty, never null");
        }
        if (kind == ParameterKind.REFINEMENT_ARGUMENT && owningRefinement.isEmpty()) {
            throw new IllegalArgumentException(
                    "a refinement argument must name the refinement it belongs to");
        }
        acceptedTypes = acceptedTypes.isEmpty()
                ? Set.of()
                : Set.copyOf(acceptedTypes);
    }

    public static Parameter of(String name) {
        return new Parameter(name, ParameterKind.NORMAL, Set.of(), Optional.empty());
    }

    public static Parameter of(String name, Set<Datatype> acceptedTypes) {
        return new Parameter(name, ParameterKind.NORMAL, acceptedTypes, Optional.empty());
    }

    /**
     * An argument taken as written, written {@code 'word} in a spec.
     *
     * <p>This is what REBOL's own loop natives declare: {@code spec-of
     * :forall} reports {@code 'word [word!]}. Being soft rather than hard
     * is observable, because it lets the caller choose the counter at run
     * time: {@code chosen: 'n  foreach (chosen) [7] [n]} gives 7.
     */
    public static Parameter quoteSoftly(String name) {
        return new Parameter(name, ParameterKind.SOFT_QUOTED, Set.of(), Optional.empty());
    }

    /**
     * An argument that arrives only when its refinement was asked for.
     *
     * <p>{@code take} takes one value and {@code take/part} takes two, so
     * the count depends on the call site rather than on the native.
     */
    public static Parameter belongTo(
            String refinement, String name, Set<Datatype> acceptedTypes) {
        return new Parameter(name, ParameterKind.REFINEMENT_ARGUMENT,
                acceptedTypes, Optional.of(refinement));
    }

    /**
     * An argument taken exactly as written, written {@code :word} in a
     * spec. Nothing at the call site opts out, which is what QUOTE needs:
     * a soft-quoted paren would evaluate, and QUOTE exists not to.
     */
    public static Parameter quoteLiterally(String name) {
        return new Parameter(name, ParameterKind.HARD_QUOTED, Set.of(), Optional.empty());
    }

    public Parameter accepting(Set<Datatype> types) {
        return kind == ParameterKind.REFINEMENT
                ? this
                : new Parameter(name, kind, types.isEmpty() ? NOTHING : types, owningRefinement);
    }

    public static Parameter ofRefinement(String name) {
        return new Parameter(name, ParameterKind.REFINEMENT, Set.of(), Optional.empty());
    }


    public AnyWordValue asWrittenInSpec() {
        return switch (kind) {
            case SOFT_QUOTED -> LitWordValue.of(name);
            case HARD_QUOTED -> GetWordValue.of(name);
            default -> WordValue.of(name);
        };
    }

    /** Whether this parameter takes a value from the block being evaluated. */
    public boolean consumesArgument() {
        return kind == ParameterKind.NORMAL
                || kind == ParameterKind.HARD_QUOTED
                || kind == ParameterKind.SOFT_QUOTED
                || kind == ParameterKind.REFINEMENT_ARGUMENT;
    }

    /** Whether a value of this datatype is acceptable here. */
    public boolean accepts(Datatype datatype) {
        return acceptedTypes.isEmpty()
                ? datatype != UnsetValue.TYPE
                : acceptedTypes.contains(datatype);
    }

    private static Set<Datatype> listEveryTypeExceptUnset() {
        Set<Datatype> types = new LinkedHashSet<>(TypesetValue.ANY_TYPE.members());
        types.remove(UnsetValue.TYPE);
        return types;
    }

    TypesetValue makeTypeset() {
        if (kind == ParameterKind.REFINEMENT) {
            return TypesetValue.of(REFINEMENTS_SLOT);
        }
        if (acceptedTypes.equals(NOTHING)) {
            return TypesetValue.of(Set.of());
        }
        return TypesetValue.of(acceptedTypes.isEmpty()
                ? listEveryTypeExceptUnset()
                : acceptedTypes);
    }
}
