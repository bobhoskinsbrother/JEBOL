package dev.jebol.domain.eval.actions;

import dev.jebol.domain.eval.Actions;
import dev.jebol.domain.eval.RefinedCallable;
import dev.jebol.domain.value.*;

import java.util.List;
import java.util.Set;

public class ComplementAction extends DefaultNative implements ActionValue {

    @Override
    public String nativeName() {
        return "complement";
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        return List.of(Parameter.of("value", Set.of(
                LogicValue.TYPE, IntegerValue.TYPE, TupleValue.TYPE,
                BinaryValue.TYPE, BitsetValue.TYPE, TypesetValue.TYPE,
                ImageValue.TYPE)));
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) ->
                switch (arguments.get(0)) {
                    case LogicValue truth -> LogicValue.of(!truth.truth());
                    case IntegerValue whole -> IntegerValue.of(~whole.magnitude());
                    case TypesetValue kinds -> new TypesetActions(kinds).complemented();
                    case TupleValue tuple -> new TupleActions().complement(tuple);
                    case Value subject when Actions.of(subject).isPresent() ->
                            Actions.of(subject).orElseThrow().complement();
                    default -> refuseArgument(arguments.get(0), "value");
                };
    }
}
