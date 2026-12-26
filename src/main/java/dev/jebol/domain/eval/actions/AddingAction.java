package dev.jebol.domain.eval.actions;

import dev.jebol.domain.eval.Asked;
import dev.jebol.domain.eval.Evaluator;
import dev.jebol.domain.eval.GrantedServices;
import dev.jebol.domain.value.Context;
import dev.jebol.domain.value.BitsetValue;
import dev.jebol.domain.value.GobValue;
import dev.jebol.domain.value.MapValue;
import dev.jebol.domain.value.ObjectValue;
import dev.jebol.domain.value.PortValue;
import dev.jebol.domain.value.Parameter;
import dev.jebol.domain.value.TypesetValue;
import dev.jebol.domain.value.Value;

import java.util.List;
import java.util.Set;

public abstract class AddingAction extends SeriesOrFileAction {

    protected AddingAction(GrantedServices granted) {
        super(granted);
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        return List.of(Parameter.of("series", TypesetValue.SERIES.membersAnd(
                        PortValue.TYPE, MapValue.TYPE, GobValue.TYPE, ObjectValue.TYPE, BitsetValue.TYPE)),
                Parameter.of("value", TypesetValue.ANY_TYPE.members()),
                Parameter.belongTo("part", "range", listPartLimitTypes()),
                Parameter.belongTo("dup", "count", listDuplicateCountTypes()));
    }

    @Override
    public Set<String> refinementsDeclaredApart() {
        return Set.of("part", "only", "dup");
    }

    protected Asked readWhatIsAskedOf(Value subject, List<Value> arguments, Set<String> refinements,
                                      Evaluator evaluator, Context context) {
        return Asked.read(subject, arguments.get(1), refinements,
                refinementArgument("dup", 0, arguments, refinements),
                refinementArgument("part", 0, arguments, refinements),
                evaluator, context);
    }
}
