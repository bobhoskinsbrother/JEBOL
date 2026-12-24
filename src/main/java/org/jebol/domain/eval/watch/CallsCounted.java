package org.jebol.domain.eval.watch;

import org.jebol.domain.eval.Evaluator;
import org.jebol.domain.value.Context;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

final class CallsCounted {

    private record Counted(Context functionsWords, int scriptCalls, Optional<Context> scriptCall) {
    }

    private static final Counted NOTHING_CALLED = new Counted(null, 0, Optional.empty());

    private final Evaluator evaluator;
    private final List<Counted> outermostFirst = new ArrayList<>();

    CallsCounted(Evaluator evaluator) {
        this.evaluator = evaluator;
    }

    int count() {
        return countInnermost().scriptCalls();
    }

    Optional<Context> findInnermost() {
        return countInnermost().scriptCall();
    }

    private Counted countInnermost() {
        int functionsOpen = evaluator.countFunctionsOpen();
        if (functionsOpen == 0) {
            return NOTHING_CALLED;
        }
        if (!isCounted(functionsOpen, evaluator.innermostFunctionsWords())) {
            countNewCalls(functionsOpen);
        }
        return outermostFirst.get(functionsOpen - 1);
    }

    private boolean isCounted(int depth, Context functionsWords) {
        return depth <= outermostFirst.size() && outermostFirst.get(depth - 1).functionsWords() == functionsWords;
    }

    private void countNewCalls(int functionsOpen) {
        NewCalls found = new NewCalls(functionsOpen);
        evaluator.visitOpenBlocksInnermostFirst(found::visit);
        while (outermostFirst.size() > found.depth) {
            outermostFirst.remove(outermostFirst.size() - 1);
        }
        Counted around = found.depth == 0 ? NOTHING_CALLED : outermostFirst.get(found.depth - 1);
        for (int at = found.bodies.size() - 1; at >= 0; at--) {
            int body = found.bodies.get(at);
            Context words = found.visited.get(body).bodyOf().orElseThrow().locals();
            around = OpenBlock.startsCall(found.visited, body)
                    ? new Counted(words, around.scriptCalls() + 1, Optional.of(words))
                    : new Counted(words, around.scriptCalls(), around.scriptCall());
            outermostFirst.add(around);
        }
    }

    private final class NewCalls {

        private final List<OpenBlock> visited = new ArrayList<>();
        private final List<Integer> bodies = new ArrayList<>();
        private int depth;
        private boolean isKnownReached;

        NewCalls(int functionsOpen) {
            this.depth = functionsOpen;
        }

        boolean visit(OpenBlock open) {
            visited.add(open);
            if (!isKnownReached && open.bodyOf().isPresent()) {
                isKnownReached = isCounted(depth, open.bodyOf().get().locals());
                if (!isKnownReached) {
                    bodies.add(visited.size() - 1);
                    depth--;
                }
            }
            return !(isKnownReached && open.hasPlace());
        }
    }
}
