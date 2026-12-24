package org.jebol.domain.eval.actions;

import org.jebol.domain.eval.Actions;
import org.jebol.domain.eval.ports.CryptPort;
import org.jebol.domain.eval.RefinedCallable;
import org.jebol.domain.value.*;

import java.util.List;
import java.util.Set;

public class TakeAction extends DefaultNative implements ActionValue {

    private final CryptPort cryptPort;

    public TakeAction(CryptPort cryptPort) {
        this.cryptPort = cryptPort;
    }

    @Override
    public String nativeName() {
        return "take";
    }

    @Override
    public boolean refusesProtectedTarget() {
        return true;
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        return List.of(Parameter.of("series"),
                Parameter.belongTo("part", "count", Set.of()));
    }

    @Override
    public Set<String> refinementsDeclaredApart() {
        return Set.of("part", "last", "deep", "all");
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) -> switch (arguments.get(0)) {
            case NoneValue nothing -> nothing;
            case PortValue port when port.schemeName().equals("crypt") -> {
                cryptPort.refuseWhenClosed(port);
                cryptPort.update(port);
                yield cryptPort.read(port);
            }
            case ImageValue picture -> refuseDatatype(picture);
            case GobValue gob -> gob.takeChildren(refinementArgument("part", 0, arguments, refinements));
            case RebolSeries series -> takeFrom(series, arguments, refinements);
            case Value anythingElse -> refuseDatatype(anythingElse);
        };
    }

    private Value takeFrom(RebolSeries series, List<Value> arguments, Set<String> refinements) {
        if (refinements.contains("all") && !(series instanceof VectorValue)) {
            return deepenIfAsked(takeSeveral(series, series.lengthFromHere()), refinements);
        }
        if (!refinements.contains("part")) {
            return deepenIfAsked(takeOne(series, refinements.contains("last")), refinements);
        }
        SeriesPart part = series.clampToTail()
                .measurePart(refinementArgument("part", 0, arguments, refinements));
        RebolSeries start = refinements.contains("last")
                ? part.start().tail().skip(-part.length())
                : part.start();
        return deepenIfAsked(takeSeveral(start, part.length()), refinements);
    }

    private Value takeOne(RebolSeries series, boolean fromEnd) {
        RebolSeries takingFrom = fromEnd && hasLastItemToTake(series) ? series.tail().skip(-1) : series;
        return Actions.of(takingFrom).orElseThrow().takeOne();
    }

    private static boolean hasLastItemToTake(RebolSeries series) {
        return series.lengthFromHere() > 0
                || series instanceof VectorValue numbers && numbers.storageLength() > 0;
    }

    private Value takeSeveral(RebolSeries series, long wanted) {
        return Actions.of(series).orElseThrow().takeSeveral(wanted);
    }

    private Value deepenIfAsked(Value taken, Set<String> refinements) {
        return refinements.contains("deep") && !(taken instanceof ObjectValue)
                ? taken.copy(taken instanceof AnyBlockValue)
                : taken;
    }
}
