package org.jebol.domain.eval;

import org.jebol.domain.value.*;

import java.util.*;

final class FunctionSpec {

    private static final String LOCALS_REFINEMENT = "local";

    private FunctionSpec() {
    }

    static List<Parameter> readParametersIn(AnyBlockValue spec) {
        List<Parameter> parameters = new ArrayList<>();
        String currentRefinement = null;
        List<Value> items = spec.remaining();
        refuseDuplicates(items);

        boolean isReturnDeclared = false;
        Parameter declaring = null;

        for (int index = 0; index < items.size(); index++) {
            switch (items.get(index)) {
                case BlockValue types -> {
                    if (declaring != null) {
                        declaring = declaring.accepting(readAcceptedTypes(types));
                    }
                }
                case StringValue ignored -> { }
                case IntegerValue ignored -> { }
                case SetWordValue word -> {
                    if (isReturnDeclared || !isReturnWithTypes(word, items, index)) {
                        throw refuseWholeSpec(spec);
                    }
                    isReturnDeclared = true;
                    index++;
                }
                case RefinementValue word -> {
                    collect(declaring, parameters);
                    currentRefinement = word.canonical();
                    declaring = Parameter.ofRefinement(word.spelling());
                }
                case AnyWordValue word when isArgumentName(word) -> {
                    collect(declaring, parameters);
                    declaring = declare(word, currentRefinement);
                }
                default -> throw refuseWholeSpec(spec);
            }
        }
        collect(declaring, parameters);
        return List.copyOf(parameters);
    }

    private static boolean isArgumentName(AnyWordValue word) {
        return word instanceof WordValue || word instanceof GetWordValue || word instanceof LitWordValue;
    }

    private static Parameter declare(AnyWordValue word, String refinement) {
        return new Parameter(word.spelling(), word.kindOfParameterItDeclares(), Set.of(),
                Optional.ofNullable(refinement));
    }

    private static void collect(Parameter declared, List<Parameter> parameters) {
        if (declared != null && !declared.owningRefinement().equals(Optional.of(LOCALS_REFINEMENT))) {
            parameters.add(declared);
        }
    }

    private static boolean isReturnWithTypes(SetWordValue word, List<Value> items, int index) {
        return word.canonical().equals("return")
                && index + 1 < items.size()
                && items.get(index + 1) instanceof BlockValue;
    }

    static List<String> readLocalNamesIn(AnyBlockValue spec) {
        List<String> locals = new ArrayList<>();
        boolean collecting = false;

        for (Value item : spec.remaining()) {
            if (item instanceof RefinementValue word) {
                collecting = word.canonical().equals(LOCALS_REFINEMENT);
                continue;
            }
            if (collecting && item instanceof AnyWordValue word) {
                locals.add(word.spelling());
            }
        }
        return List.copyOf(locals);
    }

    private static void refuseDuplicates(List<Value> items) {
        Set<String> alreadyNamed = new HashSet<>();
        for (Value item : items) {
            if (item instanceof AnyWordValue word) {
                refuseDuplicate(word, alreadyNamed);
            }
        }
    }

    private static void refuseDuplicate(
            AnyWordValue word, Set<String> alreadyNamed) {
        if (!alreadyNamed.add(word.canonical())) {
            throw new Raised(ErrorValue.of(
                    ErrorCategory.SCRIPT,
                    EvaluationFailure.DUP_VARS.errorId(),
                    EvaluationFailure.DUP_VARS.description(),
                    word));
        }
    }

    private static Raised refuseWholeSpec(
            AnyBlockValue spec) {
        return new Raised(ErrorValue.of(
                ErrorCategory.SCRIPT,
                EvaluationFailure.BAD_FUNC_DEF.errorId(),
                EvaluationFailure.BAD_FUNC_DEF.description(),
                spec.head()));
    }

    private static Set<Datatype> readAcceptedTypes(BlockValue types) {
        Set<Datatype> accepted = new HashSet<>();
        for (Value declared : types.remaining()) {
            switch (resolveTypeName(declared)) {
                case Datatype datatype -> accepted.add(datatype);
                case TypesetValue typeset -> accepted.addAll(typeset.members());
                default -> throw Raised.of(EvaluationFailure.INVALID_ARG, declared);
            }
        }
        return accepted;
    }

    private static Value resolveTypeName(Value declared) {
        if (!(declared instanceof WordValue word) || !word.spelling().endsWith("!")) {
            return declared;
        }
        Optional<Datatype> named = Catalogue.DATATYPES.findDatatypeNamed(word.spelling());
        if (named.isPresent()) {
            return named.get();
        }
        return Catalogue.DATATYPES.findTypesetNamed(word.spelling())
                .<Value>map(typeset -> typeset)
                .orElseThrow(() -> Raised.of(EvaluationFailure.INVALID_ARG, word));
    }
}
