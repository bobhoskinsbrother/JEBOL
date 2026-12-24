package org.jebol.domain.eval.watch;

import org.jebol.domain.eval.Evaluator;
import org.jebol.domain.value.AnyBlockValue;
import org.jebol.domain.value.BlockStorage;

import java.util.List;
import java.util.Optional;

public record OpenBlock(AnyBlockValue code, int position, int readUpTo, Optional<Evaluator.OpenCall> bodyOf) {

    boolean hasPlace() {
        return line() > 0;
    }

    String file() {
        return code.storage().sourceFile().orElseThrow();
    }

    int line() {
        return code.storage().lineAt(position);
    }

    static boolean startsCall(List<OpenBlock> innermostFirst, int at) {
        OpenBlock open = innermostFirst.get(at);
        if (open.bodyOf.isEmpty() || !open.code.storage().knowsItsSource()) {
            return false;
        }
        Evaluator.OpenCall call = open.bodyOf.get();
        return call.isCalledByWord() || call.function().spec().storage().knowsItsSource()
                || findNextWithPlace(innermostFirst, at + 1).filter(around -> around.gave(open)).isEmpty();
    }

    private static Optional<OpenBlock> findNextWithPlace(List<OpenBlock> innermostFirst, int from) {
        return innermostFirst.stream().skip(from).filter(OpenBlock::hasPlace).findFirst();
    }

    private boolean gave(OpenBlock body) {
        for (int at = position; at < readUpTo && at <= code.storage().length(); at++) {
            if (code.storage().at(at) instanceof AnyBlockValue argument
                    && isReadFromSamePlace(argument.storage(), body.code.storage())) {
                return true;
            }
        }
        return false;
    }

    private static boolean isReadFromSamePlace(BlockStorage argument, BlockStorage body) {
        return argument.knowsItsSource()
                && argument.sourceFile().equals(body.sourceFile())
                && argument.length() == body.length()
                && argument.lineAt(1) == body.lineAt(1);
    }
}
