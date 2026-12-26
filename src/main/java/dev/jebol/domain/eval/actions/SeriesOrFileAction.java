package dev.jebol.domain.eval.actions;

import dev.jebol.domain.eval.Evaluator;
import dev.jebol.domain.eval.GrantedServices;
import dev.jebol.domain.eval.ports.OpenFile;
import dev.jebol.domain.value.*;

import java.util.List;
import java.util.Set;

public abstract class SeriesOrFileAction extends DefaultNative implements ActionValue {

    private final GrantedServices granted;

    protected SeriesOrFileAction(GrantedServices granted) {
        this.granted = granted;
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        return acceptsWhateverComesAlong("series");
    }

    protected OpenFile findFileBehind(PortValue port, Evaluator evaluator) {
        return new OpenFile(port, evaluator, granted);
    }

    protected Set<Datatype> somewhereToStand() {
        return TypesetValue.SERIES.membersAnd(PortValue.TYPE, NoneValue.TYPE, GobValue.TYPE);
    }

    protected Set<Datatype> listOffsetTypes() {
        return TypesetValue.NUMBER.membersAnd(LogicValue.TYPE, PairValue.TYPE);
    }
}
