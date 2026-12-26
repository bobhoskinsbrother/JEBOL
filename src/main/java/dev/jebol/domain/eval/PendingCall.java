package dev.jebol.domain.eval;

import dev.jebol.domain.value.*;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Consumer;

final class PendingCall implements CallSite {

    private final Value callee;
    private final ContextSlot slot;
    private Value first;
    private Value second;
    private final Value[] arguments;
    private int supplied;
    private final int needed;
    private final boolean infix;
    private final List<String> refinements;

    private final List<String> mentioned;

    private final List<Parameter> parameters;
    private PendingCall previous;

    void stackOn(PendingCall previous) {
        this.previous = previous;
    }

    PendingCall previous() {
        return previous;
    }

    private PendingCall(
            Value callee,
            ContextSlot slot,
            boolean infix,
            List<String> refinements,
            List<String> mentioned) {
        this.callee = callee;
        this.slot = slot;
        this.infix = infix;
        this.refinements = List.copyOf(refinements);
        this.mentioned = List.copyOf(mentioned);
        this.parameters = readParametersFor(callee);
        this.needed = switch (callee) {
            case null -> 1;
            case OperatorValue operator -> operator.arity();
            case DeclaresParameters ignored -> countArgumentsWritten(parameters, mentioned);
            default -> throw Raised.of(EvaluationFailure.INVALID_ARG, callee);
        };
        this.arguments = needed > 2 ? new Value[needed] : null;
    }

    private int startedAt = -1;
    private Value calledThrough;

    void startAt(int position, Value calledThrough) {
        this.startedAt = position;
        this.calledThrough = calledThrough;
    }

    private Raised deferredRefusal;

    void deferRefusal(Raised refusal) {
        this.deferredRefusal = refusal;
    }

    boolean isRefused() {
        return deferredRefusal != null;
    }

    void raiseRefusal() {
        if (deferredRefusal != null) {
            throw deferredRefusal;
        }
    }

    int startedAt() {
        return startedAt;
    }

    private boolean entered;
    private Parameter filledByOperatorWithNothingOnLeft;

    void loseLastFrameWord() {
        filledByOperatorWithNothingOnLeft = findParameterBeingFilled();
    }

    Optional<Parameter> findParameterOperatorFilled() {
        return Optional.ofNullable(filledByOperatorWithNothingOnLeft);
    }

    boolean isPrefixCall() {
        return !infix && callee instanceof AnyFunctionValue;
    }

    @Override
    public void enter() {
        entered = true;
    }

    boolean isRunning() {
        return entered;
    }

    Optional<String> findNameInBacktrace() {
        if (!entered) {
            return Optional.empty();
        }
        return callee instanceof AnyFunctionValue
                ? Optional.of(nameInArgumentError())
                : Optional.empty();
    }

    Parameter findParameterBeingFilled() {
        return consumeAt(supplied);
    }

    Value describeArgumentStillWanted() {
        Parameter wanted = consumeAt(supplied);
        return wanted != null ? wanted.asWrittenInSpec() : NoneValue.none();
    }

    @Override
    public String nameInArgumentError() {
        return switch (calledThrough) {
            case AnyWordValue word -> word.spelling();
            case Datatype type -> type.literalSpelling();
            case null, default -> UNNAMED_CALL;
        };
    }

    boolean isCalledByWord() {
        return calledThrough instanceof AnyWordValue;
    }

    private static final String UNNAMED_CALL = "-unnamed-";

    private List<Parameter> consuming;

    private Parameter consumeAt(int index) {
        if (callee == null) {
            return null;
        }
        if (mentioned.isEmpty() && needed == parameters.size() && !(callee instanceof OperatorValue)) {
            return parameters.get(index);
        }
        if (needed <= 2) {
            return findParameterForSmallCall(index);
        }
        List<Parameter> sequence = listConsumingSequence();
        return index < sequence.size() ? sequence.get(index) : null;
    }

    private Parameter findParameterForSmallCall(int index) {
        for (int group = -1; group < mentioned.size(); group++) {
            String owner = group < 0 ? null : mentioned.get(group);
            for (int at = 0; at < parameters.size(); at++) {
                Parameter parameter = parameters.get(at);
                if (parameter.consumesArgument()
                        && Objects.equals(owner, parameter.owningRefinement().orElse(null))
                        && index-- == 0) {
                    return parameter;
                }
            }
        }
        return null;
    }

    boolean wantsUnevaluated(Value upcoming) {
        Parameter taking = consumeAt(supplied);
        if (taking == null) {
            return false;
        }
        return switch (taking.kind()) {
            case HARD_QUOTED -> true;
            case SOFT_QUOTED -> !optsIntoEvaluation(upcoming);
            default -> false;
        };
    }

    boolean takesNextValueAsWritten() {
        Parameter taking = consumeAt(supplied);
        return taking != null
                && switch (taking.kind()) {
                    case HARD_QUOTED, SOFT_QUOTED -> true;
                    default -> false;
                };
    }

    private static boolean optsIntoEvaluation(Value upcoming) {
        return upcoming instanceof GetWordValue
                || upcoming instanceof ParenValue
                || upcoming instanceof GetPathValue;
    }

    static PendingCall prefix(Value callee, List<String> refinements, List<String> mentioned) {
        return new PendingCall(callee, null, false, refinements, mentioned);
    }

    List<String> refinements() {
        return refinements;
    }

    static PendingCall makeInfix(OperatorValue operator, Value leftOperand) {
        PendingCall call = new PendingCall(operator, null, true, List.of(), List.of());
        call.accept(leftOperand);
        return call;
    }

    static PendingCall makeAssignment(ContextSlot slot) {
        return new PendingCall(null, slot, false, List.of(), List.of());
    }

    private Consumer<Value> destination;

    static PendingCall makeAssignmentInto(Consumer<Value> destination) {
        PendingCall call = new PendingCall(null, null, false, List.of(), List.of());
        call.destination = destination;
        return call;
    }

    Consumer<Value> destination() {
        return destination;
    }

    boolean isInfix() {
        return infix;
    }

    private static List<Parameter> readParametersFor(Value callee) {
        return switch (callee) {
            case DeclaresParameters function -> function.parameters();
            case OperatorValue operator -> readParametersFor(operator.underlying());
            case null, default -> List.of();
        };
    }

    private static int countArgumentsWritten(
            List<Parameter> parameters, List<String> mentioned) {
        int counted = 0;
        for (int index = 0; index < parameters.size(); index++) {
            Parameter parameter = parameters.get(index);
            Optional<String> owner = parameter.owningRefinement();
            if (parameter.consumesArgument() && (owner.isEmpty() || mentioned.contains(owner.orElseThrow()))) {
                counted++;
            }
        }
        return counted;
    }

    void accept(Value argument) {
        if (arguments != null) {
            arguments[supplied] = argument;
        } else if (supplied == 0) {
            first = argument;
        } else {
            second = argument;
        }
        supplied++;
    }

    boolean isSatisfied() {
        return supplied >= needed;
    }

    boolean isAssignment() {
        if (destination != null) {
            return true;
        }
        return slot != null;
    }

    Value callee() {
        return callee;
    }

    ContextSlot slot() {
        return slot;
    }

    Value takeOnlyArgument() {
        return first;
    }

    List<Value> listArgumentsInDeclaredOrder() {
        if ((mentioned.size() < 2 && mentioned.size() == refinements.size())
                || supplied != consumingCount()) {
            return switch (supplied) {
                case 0 -> List.of();
                case 1 -> List.of(first);
                case 2 -> List.of(first, second);
                default -> List.of(arguments);
            };
        }
        List<Value> lined = new ArrayList<>(supplied);
        List<Parameter> sequence = listConsumingSequence();
        for (Parameter wanted : listWhatIsConsumedInDeclaredOrder()) {
            boolean granted = wanted.owningRefinement()
                    .map(refinements::contains).orElse(true);
            int at = sequence.indexOf(wanted);
            if (granted && at >= 0) {
                lined.add(argumentAt(at));
            }
        }
        return List.copyOf(lined);
    }

    private Value argumentAt(int index) {
        if (arguments != null) {
            return arguments[index];
        }
        return index == 0 ? first : second;
    }

    private int consumingCount() {
        return listConsumingSequence().size();
    }

    private List<Parameter> listWhatIsConsumedInDeclaredOrder() {
        List<Parameter> declared = new ArrayList<>(parameters.size());
        for (Parameter parameter : parameters) {
            if (parameter.consumesArgument()) {
                declared.add(parameter);
            }
        }
        return declared;
    }

    private List<Parameter> listConsumingSequence() {
        if (consuming == null) {
            List<Parameter> sequence = new ArrayList<>(parameters.size());
            for (Parameter parameter : parameters) {
                if (parameter.consumesArgument() && parameter.owningRefinement().isEmpty()) {
                    sequence.add(parameter);
                }
            }
            for (String refinement : mentioned) {
                for (Parameter parameter : parameters) {
                    if (parameter.consumesArgument()
                            && parameter.owningRefinement().filter(refinement::equals).isPresent()) {
                        sequence.add(parameter);
                    }
                }
            }
            consuming = sequence;
        }
        return consuming;
    }
}
